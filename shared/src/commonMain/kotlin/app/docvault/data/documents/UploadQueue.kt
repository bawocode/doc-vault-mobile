package app.docvault.data.documents

import app.docvault.data.remote.ApiException
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Something the user should hear about (snackbars). */
sealed interface UploadOutcome {
    val title: String
    data class Duplicate(override val title: String) : UploadOutcome
    data class Failed(override val title: String, val code: String) : UploadOutcome
}

/** Live per-upload transfer state for the card ("Uploading 46 %", "Connection lost…"). */
data class UploadProgress(val bytesSent: Long, val waitingForNetwork: Boolean = false)

/**
 * Foreground resumable uploads (data-flows §1). One file at a time, parts PUT straight to S3 with
 * presigned URLs. Progress is persisted per part, so pausing, losing the connection or killing the
 * app resumes from the last completed part; on resume the server's ListParts is the truth.
 */
class UploadQueue(
    private val api: DocumentsApi,
    private val store: LibraryStore,
    private val files: LocalFiles,
    private val retryDelayMs: (attempt: Int) -> Long = { attempt -> (2_000L shl attempt.coerceAtMost(5)).coerceAtMost(60_000L) },
) {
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

    /** Processes the queue until cancelled (foreground lifetime). */
    suspend fun run() = coroutineScope {
        while (true) {
            val next = store.allUploads().firstOrNull { it.state == UploadState.Queued || it.state == UploadState.Uploading }
            if (next == null) {
                wake.receive()
                continue
            }
            val job = launch { process(next.documentId) }
            current = next.documentId to job
            job.join()
            current = null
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
                // "Connection lost during upload — resumes automatically" (DS-4): keep trying.
                _progress.update { it + (id to (it[id] ?: UploadProgress(0)).copy(waitingForNetwork = true)) }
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
        finish(upload)
    }

    private suspend fun finish(upload: PendingUpload) {
        store.removeUpload(upload.documentId)
        files.delete(upload.stagedPath)
        _progress.update { it - upload.documentId }
    }

    private fun report(upload: PendingUpload, done: Set<Int>) {
        val sent = minOf(done.size * (upload.partSize ?: 0L), upload.sizeBytes)
        _progress.update { it + (upload.documentId to UploadProgress(sent)) }
    }
}
