package app.docvault.data.documents

import app.docvault.data.remote.ApiException
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.docvault.platform.NetworkStatus
import kotlinx.coroutines.launch

/** Something the user should hear about (snackbars). */
sealed interface UploadOutcome {
    val title: String
    data class Duplicate(override val title: String) : UploadOutcome
    data class Failed(override val title: String, val code: String) : UploadOutcome
}

/** Why queued uploads aren't moving (offline queue, card labels). */
enum class UploadWait { Network, WiFi }

/** Live per-upload transfer state for the card ("Uploading 46 %", "Waiting for Wi-Fi"…). */
data class UploadProgress(val bytesSent: Long, val waitingForNetwork: Boolean = false, val waitingForWifi: Boolean = false)

/**
 * Resumable uploads (data-flows §1). One file at a time, parts PUT straight to S3 with presigned URLs.
 * Progress is persisted per part, so pausing, losing the connection or killing the app resumes from
 * the last completed part; on resume the server's ListParts is the truth.
 *
 * Runs in the foreground ([run]) and from a background worker ([drain], Stage 7); a mutex makes sure
 * only one of them uploads at a time. Nothing is sent offline, or on mobile data when the user chose
 * "uploads wait for Wi-Fi".
 */
class UploadQueue(
    private val api: DocumentsApi,
    private val store: LibraryStore,
    private val files: LocalFiles,
    private val retryDelayMs: (attempt: Int) -> Long = { attempt -> (2_000L shl attempt.coerceAtMost(5)).coerceAtMost(60_000L) },
    private val network: StateFlow<NetworkStatus> = MutableStateFlow(NetworkStatus.Unknown),
    private val wifiOnly: StateFlow<Boolean> = MutableStateFlow(false),
    /** After a successful upload: keep the staged file as the offline copy (true) instead of deleting it. */
    private val keepAsOfflineCopy: suspend (PendingUpload) -> Boolean = { false },
) {
    private val mutex = Mutex()
    private val _completed = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** Document ids whose upload finished: queued offline edits can now be sent. */
    val completed: SharedFlow<String> = _completed.asSharedFlow()

    /** Why uploads can't run right now, or null if they can. */
    fun blockedBy(): UploadWait? {
        val n = network.value
        return when {
            !n.online -> UploadWait.Network
            wifiOnly.value && !n.unmetered -> UploadWait.WiFi
            else -> null
        }
    }

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val _progress = MutableStateFlow<Map<String, UploadProgress>>(emptyMap())
    val progress: StateFlow<Map<String, UploadProgress>> = _progress.asStateFlow()
    private val _outcomes = MutableSharedFlow<UploadOutcome>(extraBufferCapacity = 8)
    val outcomes: SharedFlow<UploadOutcome> = _outcomes.asSharedFlow()

    private var current: Pair<String, Job>? = null

    fun kick() {
        wake.trySend(Unit)
    }

    suspend fun enqueue(upload: PendingUpload) {
        store.addUpload(upload)
        kick()
    }

    suspend fun pause(id: String) {
        store.setUploadState(id, UploadState.Paused)
        current?.takeIf { it.first == id }?.second?.cancel()
    }

    suspend fun resume(id: String) {
        store.setUploadState(id, UploadState.Queued)
        kick()
    }

    /** Stops an upload for good: aborts the multipart upload server-side and drops the staged copy. */
    suspend fun cancel(id: String) {
        val upload = store.upload(id) ?: return
        current?.takeIf { it.first == id }?.second?.cancel()
        upload.uploadId?.let { runCatching { api.abortUpload(it) } }
        finish(upload)
    }

    /** Processes the queue until cancelled (foreground lifetime); re-checks when the network or setting changes. */
    suspend fun run() = coroutineScope {
        launch { combine(network, wifiOnly) { _, _ -> }.collect { kick() } }
        while (true) {
            drain()
            wake.receive()
        }
    }

    /**
     * Uploads everything that can go now, then returns: true when nothing is left waiting (queue empty,
     * or only paused/failed items), false when uploads are held back by the network or the Wi-Fi rule.
     */
    suspend fun drain(): Boolean = mutex.withLock { coroutineScope { drainLocked(this) } }

    private suspend fun drainLocked(scope: CoroutineScope): Boolean {
        while (true) {
            val next = store.allUploads().firstOrNull { it.state == UploadState.Queued || it.state == UploadState.Uploading }
                ?: return true
            val blocked = blockedBy()
            markWaiting(blocked)
            if (blocked != null) return false
            val job = scope.launch { process(next.documentId) }
            current = next.documentId to job
            job.join()
            current = null
        }
    }

    suspend fun hasWork(): Boolean = store.allUploads().any { it.state == UploadState.Queued || it.state == UploadState.Uploading }

    private suspend fun markWaiting(blocked: UploadWait?) {
        val waiting = store.allUploads().filter { it.state == UploadState.Queued || it.state == UploadState.Uploading }.map { it.documentId }
        _progress.update { m ->
            m + waiting.associateWith { id ->
                (m[id] ?: UploadProgress(0)).copy(waitingForNetwork = blocked == UploadWait.Network, waitingForWifi = blocked == UploadWait.WiFi)
            }
        }
    }

    private suspend fun process(id: String) {
        var attempt = 0
        while (true) {
            val upload = store.upload(id) ?: return
            if (upload.state == UploadState.Paused || upload.state == UploadState.Failed) return
            try {
                store.setUploadState(id, UploadState.Uploading)
                transfer(upload)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException.Network) {
                // "Connection lost during upload — resumes automatically" (DS-4): keep trying, unless the
                // device is now offline or on mobile data with Wi-Fi-only on: then hand back and wait.
                _progress.update { it + (id to (it[id] ?: UploadProgress(0)).copy(waitingForNetwork = true)) }
                if (blockedBy() != null) return
                delay(retryDelayMs(attempt++))
            } catch (e: ApiException.Http) {
                if (e.code == "UPLOAD_INCOMPLETE" && attempt++ < 3) continue // re-read ListParts, send what's missing
                Logger.w { "upload $id failed: ${e.status} ${e.code}" }
                store.setUploadState(id, UploadState.Failed, e.code)
                _outcomes.tryEmit(UploadOutcome.Failed(upload.title, e.code))
                return
            }
        }
    }

    private suspend fun transfer(start: PendingUpload) {
        var upload = start
        val urls = mutableMapOf<Int, String>()
        if (upload.uploadId == null) {
            val r = api.initiateUpload(
                InitiateUploadRequest(
                    documentId = upload.documentId,
                    filename = upload.filename,
                    mimeType = upload.mimeType,
                    sizeBytes = upload.sizeBytes,
                    sha256 = upload.sha256,
                    pageCount = upload.pageCount,
                    // Only a title the user typed is sent; otherwise the server derives it from the filename
                    // (title_source=filename), so the summary can replace it with a better one.
                    title = upload.title.takeIf { it != upload.filename.substringBeforeLast('.') },
                    categoryIds = upload.categoryIds.ifEmpty { null },
                ),
            )
            if (r.status == "duplicate") {
                // Same bytes already in the library: the server linked the chosen categories instead.
                _outcomes.tryEmit(UploadOutcome.Duplicate(upload.title))
                finish(upload)
                return
            }
            store.setUploadSession(upload.documentId, r.uploadId!!, r.partSize!!, r.partCount!!)
            r.parts.forEach { urls[it.partNumber] = it.url }
            upload = store.upload(upload.documentId)!!
        } else {
            val s = api.uploadStatus(upload.uploadId!!)
            when (s.status) {
                "completed" -> return complete(upload)
                "aborted", "expired" -> throw ApiException.Http(410, "UPLOAD_EXPIRED", "upload session ended", null)
            }
            store.setPartsDone(upload.documentId, s.completedParts.toSet())
            upload = store.upload(upload.documentId)!!
        }

        val uploadId = upload.uploadId!!
        val partSize = upload.partSize!!
        val done = upload.partsDone.toMutableSet()
        report(upload, done)
        for (part in 1..upload.partCount!!) {
            if (part in done) continue
            val offset = (part - 1) * partSize
            val bytes = files.read(upload.stagedPath, offset, minOf(partSize, upload.sizeBytes - offset).toInt())
            var url = urls[part] ?: refill(uploadId, part, upload.partCount, done, urls)
            try {
                api.putPart(url, bytes)
            } catch (e: ApiException.Http) {
                if (e.status != 403) throw e
                urls.clear() // presigned URLs expired (15 min): fetch fresh ones once
                url = refill(uploadId, part, upload.partCount, done, urls)
                api.putPart(url, bytes)
            }
            done += part
            store.setPartsDone(upload.documentId, done)
            report(upload, done)
        }
        complete(upload)
    }

    private suspend fun refill(uploadId: String, from: Int, count: Int, done: Set<Int>, urls: MutableMap<Int, String>): String {
        val wanted = (from..count).filterNot { it in done }.take(20)
        api.partUrls(uploadId, wanted).forEach { urls[it.partNumber] = it.url }
        return urls[from] ?: error("server returned no URL for part $from")
    }

    private suspend fun complete(upload: PendingUpload) {
        val doc = api.completeUpload(upload.uploadId!!)
        store.upsert(doc)
        val kept = runCatching { keepAsOfflineCopy(upload) }.getOrDefault(false)
        finish(upload, deleteStaged = !kept)
        _completed.tryEmit(upload.documentId)
    }

    private suspend fun finish(upload: PendingUpload, deleteStaged: Boolean = true) {
        store.removeUpload(upload.documentId)
        if (deleteStaged) files.delete(upload.stagedPath)
        _progress.update { it - upload.documentId }
    }

    private fun report(upload: PendingUpload, done: Set<Int>) {
        val sent = minOf(done.size * (upload.partSize ?: 0L), upload.sizeBytes)
        _progress.update { it + (upload.documentId to UploadProgress(sent)) }
    }

    /** Sent bytes so far, from persisted parts (the queue screen shows "Waiting · 12 % sent" after a restart). */
    fun sentBytes(upload: PendingUpload): Long = minOf(upload.partsDone.size * (upload.partSize ?: 0L), upload.sizeBytes)
}
