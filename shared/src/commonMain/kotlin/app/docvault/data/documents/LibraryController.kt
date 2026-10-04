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
    /** The server refused a category change (e.g. CATEGORY_NAME_TAKEN, CATEGORY_DEPTH). */
    data class CategoryRefused(val code: String) : LibraryMessage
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

    // --- Stage 4: card edits, tags, the categorise sheet, moving documents ------------------------

    /** Inline edits (title / summary / key points); the server marks them user-edited (CARD-5). */
    suspend fun edit(id: String, request: UpdateDocumentRequest) = act(id) { api.update(id, request) }

    suspend fun addTag(id: String, name: String) = act(id) { api.addTag(id, name) }

    suspend fun removeTag(id: String, tagId: String) = act(id) { api.removeTag(id, tagId) }

    /** The categorise sheet (CAT-7): accept, skip, or change (chosen categories + kept tags). */
    suspend fun resolveSuggestion(id: String, action: String, categoryIds: List<String>? = null, keepTagIds: List<String>? = null) =
        act(id) { api.suggestion(id, SuggestionRequest(action, categoryIds, keepTagIds)) }

    /** "Move to category…" (SCR-p36): set-replace the document's categories. */
    suspend fun setCategories(id: String, categoryIds: List<String>) = act(id) { api.setCategories(id, categoryIds) }

    /** Select mode → Move: adds the chosen categories to every selected document. */
    suspend fun addToCategories(ids: Collection<String>, categoryIds: List<String>): Int {
        val results = runCatching { api.bulk(BulkRequest("addCategory", ids.toList(), categoryIds)) }.getOrElse {
            _messages.emit(LibraryMessage.ActionFailed("${ids.size} documents"))
            return 0
        }
        sync.request()
        return results.count { it.ok }
    }

    suspend fun tagSuggestions(prefix: String): List<TagDto> = runCatching { api.tags(prefix) }.getOrDefault(emptyList())

    // --- categories (manage screen). Changes arrive back through sync. ------------------------------

    suspend fun createCategory(name: String, colorKey: String, parentId: String? = null): CategoryDto? =
        categoryCall(name) { api.createCategory(CreateCategoryRequest(name.trim(), colorKey, "folder", parentId)) }

    suspend fun renameCategory(id: String, name: String) = categoryCall(name) { api.renameCategory(id, name.trim()) }

    suspend fun moveCategory(id: String, parentId: String?) = categoryCall("category") { api.moveCategory(id, parentId) }

    suspend fun mergeCategory(id: String, into: String) = categoryCall("category") { api.mergeCategory(id, into) }

    suspend fun deleteCategory(id: String) = categoryCall("category") { api.deleteCategory(id) }

    suspend fun orderCategories(ids: List<String>) = categoryCall("categories") { api.orderCategories(ids) }

    private suspend fun <T> categoryCall(label: String, call: suspend () -> T): T? = try {
        call().also { sync.syncNow() }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        val code = (e as? app.docvault.data.remote.ApiException.Http)?.code
        _messages.emit(if (code != null) LibraryMessage.CategoryRefused(code) else LibraryMessage.ActionFailed(label))
        null
    }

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
