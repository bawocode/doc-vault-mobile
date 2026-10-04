package app.docvault.data.documents

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** User-facing results of library actions, rendered as snackbars (DS-3). */
sealed interface LibraryMessage {
    data class Deleted(val title: String) : LibraryMessage
    data class DeleteFailed(val title: String) : LibraryMessage
    data class Upload(val outcome: UploadOutcome) : LibraryMessage
    data class ActionFailed(val title: String) : LibraryMessage
}

/**
 * The library's foreground work and user actions: sync, live events, the upload queue, delete and
 * retry. [runForeground] runs while the app is visible (cancelled in the background and on sign-out).
 */
class LibraryController(
    private val api: DocumentsApi,
    private val store: LibraryStore,
    private val files: LocalFiles,
    val sync: SyncEngine,
    val uploads: UploadQueue,
    private val events: EventsClient,
    val progress: ProgressTracker,
    val thumbnails: Thumbnails,
    private val cache: app.docvault.data.viewer.DocumentCache,
) {
    private val _messages = MutableSharedFlow<LibraryMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<LibraryMessage> = _messages.asSharedFlow()

    suspend fun runForeground() = coroutineScope {
        launch { sync.loop() }
        launch { events.run(onSync = sync::request) }
        launch { uploads.run() }
        launch { uploads.outcomes.collect { _messages.emit(LibraryMessage.Upload(it)) } }
        launch { runCatching { cache.sweep { store.document(it) != null } } } // 30-day viewer cache
        sync.request()
    }

    /** Deletion is real and final (DS-3): hide at once, then ask the server; restore if it fails. */
    suspend fun delete(id: String) {
        val doc = store.document(id)
        if (doc == null) {
            uploads.cancel(id) // a card that only exists on this phone (still uploading)
            return
        }
        store.markDeleting(id)
        try {
            api.delete(id)
            _messages.emit(LibraryMessage.Deleted(doc.title))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            store.upsert(doc)
            _messages.emit(LibraryMessage.DeleteFailed(doc.title))
        }
    }

    suspend fun retry(id: String) = act(id) { api.retry(id) }

    suspend fun keepFileOnly(id: String) = act(id) { api.keepFileOnly(id) }

    suspend fun detail(id: String): DocumentDetailDto? = runCatching { api.detail(id) }.getOrNull()

    /** Sign-out (OFF-8): local rows, staged uploads, cached thumbnails, live hints. */
    suspend fun wipe() {
        store.clear()
        files.wipe()
        thumbnails.clear()
        progress.clear()
    }

    private suspend fun act(id: String, call: suspend () -> DocumentDto) {
        val title = store.document(id)?.title ?: return
        try {
            store.upsert(call())
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _messages.emit(LibraryMessage.ActionFailed(title))
        }
    }
}
