package app.docvault.data.offline

import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.DocumentsApi
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.UpdateDocumentRequest
import app.docvault.data.remote.ApiException
import app.docvault.data.remote.ApiJson
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Edits that work offline (OFF-7): rename, summary, categories and favourite are recorded per field, shown on this
 * phone at once, and sent when the server can take them — after reconnecting, or after the document's
 * upload completes. Per field, the last edit wins (ADR-0008): the outbox keeps only the newest value, and
 * the server applies whatever arrives last.
 */
class Outbox(
    private val store: OfflineStore,
    private val library: LibraryStore,
    private val api: DocumentsApi,
    private val now: () -> Long,
) {
    private val mutex = Mutex()
    private val _refused = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Titles of documents whose queued edit the server refused (snackbar). */
    val refused: SharedFlow<String> = _refused.asSharedFlow()

    suspend fun edit(id: String, title: String? = null, summary: String? = null, categoryIds: List<String>? = null, favourite: Boolean? = null) {
        val upload = library.upload(id)
        if (upload != null && summary == null && favourite == null) {
            val notStarted = library.editPendingUpload(id, title ?: upload.title, categoryIds ?: upload.categoryIds)
            if (notStarted) return // travels with initiate ("chosen while offline, applied on upload")
        }
        val at = now()
        title?.let { store.putOutbox(OutboxEntry(id, TITLE, it, at)) }
        summary?.let { store.putOutbox(OutboxEntry(id, SUMMARY, it, at)) }
        categoryIds?.let { store.putOutbox(OutboxEntry(id, CATEGORIES, encode(it), at)) }
        favourite?.let { store.putOutbox(OutboxEntry(id, FAVOURITE, it.toString(), at)) }
        library.document(id)?.let { library.upsert(overlay(it)) }
        flush()
    }

    /** Re-applies queued edits after a sync page wrote server versions over the local rows. */
    suspend fun reapply(documents: Collection<DocumentDto>) {
        for (doc in documents) {
            if (store.outboxFor(doc.id).isNotEmpty()) library.upsert(overlay(doc))
        }
    }

    /** The document with its queued edits applied. */
    suspend fun overlay(doc: DocumentDto): DocumentDto = store.outboxFor(doc.id).fold(doc) { d, e ->
        when (e.field) {
            TITLE -> d.copy(title = e.value)
            SUMMARY -> d.copy(summary = e.value)
            CATEGORIES -> d.copy(categoryIds = decode(e.value))
            // Shown at once; the server sets the real time. Keep an existing time so the order holds.
            FAVOURITE -> d.copy(favouritedAt = if (e.value == "true") d.favouritedAt ?: kotlin.time.Instant.fromEpochMilliseconds(e.updatedAt).toString() else null)
            else -> d
        }
    }

    /**
     * Sends what the server can take now. Returns false if the network failed (entries stay queued).
     * Documents still uploading wait; documents that no longer exist drop their edits.
     */
    suspend fun flush(): Boolean = mutex.withLock {
        for ((id, entries) in store.outbox().groupBy { it.documentId }) {
            if (library.upload(id) != null) continue // after the upload completes
            val title = library.document(id)?.title
            try {
                val fields = entries.associateBy { it.field }
                var doc: DocumentDto? = null
                if (fields[TITLE] != null || fields[SUMMARY] != null || fields[FAVOURITE] != null) {
                    doc = api.update(
                        id,
                        UpdateDocumentRequest(title = fields[TITLE]?.value, summary = fields[SUMMARY]?.value, favourite = fields[FAVOURITE]?.value?.toBooleanStrict()),
                    )
                }
                fields[CATEGORIES]?.let { doc = api.setCategories(id, decode(it.value)) }
                entries.forEach { store.deleteOutbox(it) } // a newer edit made meanwhile has a new timestamp and stays
                doc?.let { library.upsert(overlay(it)) }
            } catch (e: ApiException.Network) {
                return@withLock false
            } catch (e: ApiException.Http) {
                // Gone (404) or refused (e.g. a category deleted meanwhile): don't retry forever.
                store.deleteOutboxFor(id)
                if (e.status != 404 && title != null) _refused.tryEmit(title)
            }
        }
        true
    }

    suspend fun pending(): Int = store.outbox().map { it.documentId }.distinct().size

    companion object {
        const val TITLE = "title"
        const val SUMMARY = "summary"
        const val CATEGORIES = "categoryIds"
        const val FAVOURITE = "favourite"
        private val idList = ListSerializer(String.serializer())
        private fun encode(ids: List<String>) = ApiJson.encodeToString(idList, ids)
        private fun decode(value: String): List<String> = ApiJson.decodeFromString(idList, value)
    }
}
