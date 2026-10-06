package app.docvault.data.documents

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.docvault.data.remote.ApiJson
import app.docvault.db.DocVaultDatabase
import app.docvault.db.Upload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A picked file waiting to reach the server (a row of the local `upload` table). */
data class PendingUpload(
    val documentId: String,
    val stagedPath: String,
    val thumbPath: String?,
    val filename: String,
    val title: String,
    val mimeType: String,
    val fileType: String,
    val sizeBytes: Long,
    val sha256: String,
    val pageCount: Int?,
    val categoryIds: List<String>,
    val uploadId: String? = null,
    val partSize: Long? = null,
    val partCount: Int? = null,
    val partsDone: Set<Int> = emptySet(),
    val state: UploadState = UploadState.Queued,
    val errorCode: String? = null,
    val createdAt: Long,
)

enum class UploadState(val key: String) {
    Queued("queued"), Uploading("uploading"), Paused("paused"), Failed("failed");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: Queued
    }
}

/** Local library + upload queue persistence. An interface so engines are testable without SQLite. */
interface LibraryStore {
    fun feed(): Flow<List<DocumentDto>>
    fun categories(): Flow<List<CategoryDto>>
    fun uploads(): Flow<List<PendingUpload>>

    suspend fun cursor(): String?
    suspend fun saveCursor(cursor: String?)
    /** One sync page in one transaction: upserts, tombstones and the new cursor together. */
    suspend fun applySyncPage(page: SyncResponseDto)
    /** After a full sync: anything the server didn't return no longer exists. */
    suspend fun retainDocuments(ids: Set<String>)
    suspend fun upsert(doc: DocumentDto)
    suspend fun document(id: String): DocumentDto?
    suspend fun remove(id: String)
    /** Hides a document locally while its delete is in flight. */
    suspend fun markDeleting(id: String)
    suspend fun findBySha(sha256: String): DocumentDto?

    suspend fun allUploads(): List<PendingUpload>
    suspend fun addUpload(upload: PendingUpload)
    suspend fun upload(id: String): PendingUpload?
    suspend fun setUploadSession(id: String, uploadId: String, partSize: Long, partCount: Int)
    suspend fun setPartsDone(id: String, parts: Set<Int>)
    suspend fun setUploadState(id: String, state: UploadState, errorCode: String? = null)
    suspend fun removeUpload(id: String)
    /**
     * Renames or recategorises a queued upload. Returns true if it hasn't started on the server (the edit
     * travels with initiate), false if it has started or doesn't exist (the edit needs the outbox).
     */
    suspend fun editPendingUpload(id: String, title: String, categoryIds: List<String>): Boolean

    suspend fun clear()
}

class SqlLibraryStore(private val db: DocVaultDatabase) : LibraryStore {
    private val q get() = db.libraryQueries
    private val s get() = db.searchQueries

    override fun feed(): Flow<List<DocumentDto>> =
        q.feed().asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map(::decode) }

    override fun categories(): Flow<List<CategoryDto>> =
        q.categories().asFlow().mapToList(Dispatchers.IO).map { rows ->
            rows.map { CategoryDto(it.id, it.name, it.color_key, it.icon_key, it.parent_id, it.sort_order.toInt(), it.document_count.toInt()) }
        }

    override fun uploads(): Flow<List<PendingUpload>> =
        q.uploads().asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map(::toPending) }

    override suspend fun cursor(): String? = q.syncCursor().awaitAsOneOrNull()?.cursor

    override suspend fun saveCursor(cursor: String?) {
        q.saveSyncCursor(cursor)
    }

    override suspend fun applySyncPage(page: SyncResponseDto) {
        db.transaction {
            page.documents.forEach { put(it) }
            page.categories.forEach {
                q.upsertCategory(it.id, it.name, it.colorKey, it.iconKey, it.parentId, it.sortOrder.toLong(), it.documentCount.toLong())
            }
            page.tombstones.forEach { t ->
                when (t.entity) {
                    "document" -> {
                        q.deleteDocument(t.id)
                        unindex(t.id)
                    }
                    "category" -> q.deleteCategory(t.id)
                }
            }
            q.saveSyncCursor(page.nextCursor)
        }
    }

    override suspend fun retainDocuments(ids: Set<String>) {
        val local = q.feed().awaitAsList().map(::decode).map { it.id }
        db.transaction {
            local.filterNot { it in ids }.forEach {
                q.deleteDocument(it)
                unindex(it)
            }
        }
    }

    override suspend fun upsert(doc: DocumentDto) {
        put(doc)
    }

    override suspend fun document(id: String): DocumentDto? = q.documentById(id).awaitAsOneOrNull()?.let(::decode)

    override suspend fun remove(id: String) {
        db.transaction {
            q.deleteDocument(id)
            unindex(id)
        }
    }

    override suspend fun markDeleting(id: String) {
        document(id)?.let { put(it.copy(status = "deleting")) }
    }

    override suspend fun findBySha(sha256: String): DocumentDto? =
        q.documentBySha(sha256).awaitAsOneOrNull()?.let { document(it.id) }

    override suspend fun allUploads(): List<PendingUpload> = q.uploads().awaitAsList().map(::toPending)

    override suspend fun addUpload(upload: PendingUpload) {
        with(upload) {
            q.insertUpload(
                documentId, stagedPath, thumbPath, filename, title, mimeType, fileType, sizeBytes, sha256,
                pageCount?.toLong(), categoryIds.joinToString(","), createdAt,
            )
        }
    }

    override suspend fun upload(id: String): PendingUpload? = q.uploadById(id).awaitAsOneOrNull()?.let(::toPending)

    override suspend fun setUploadSession(id: String, uploadId: String, partSize: Long, partCount: Int) {
        q.setUploadSession(uploadId, partSize, partCount.toLong(), id)
    }

    override suspend fun setPartsDone(id: String, parts: Set<Int>) {
        q.setUploadParts(parts.sorted().joinToString(","), id)
    }

    override suspend fun setUploadState(id: String, state: UploadState, errorCode: String?) {
        q.setUploadState(state.key, errorCode, id)
    }

    override suspend fun removeUpload(id: String) {
        q.deleteUpload(id)
    }

    override suspend fun editPendingUpload(id: String, title: String, categoryIds: List<String>): Boolean {
        val u = q.uploadById(id).executeAsOneOrNull() ?: return false
        q.editPendingUpload(title, categoryIds.joinToString(","), id)
        return u.upload_id == null
    }

    override suspend fun clear() {
        db.transaction {
            q.clearDocuments()
            q.clearCategories()
            q.clearSyncState()
            q.clearUploads()
            s.clearCards()
            s.clearPages()
            s.clearCachedFiles()
            s.clearRecentSearches()
            db.promptsQueries.clearPrompted()
        }
    }

    private suspend fun put(doc: DocumentDto) {
        q.upsertDocument(doc.id, doc.sha256, doc.status, doc.createdAt, ApiJson.encodeToString(DocumentDto.serializer(), doc))
        // card_fts follows the card in the same statement sequence, so the index can't drift (ADR-0011).
        s.deleteCard(doc.id)
        if (doc.status != "deleting") s.insertCard(doc.id, doc.title, cardBody(doc))
    }

    private suspend fun unindex(id: String) {
        s.deleteCard(id)
        s.deletePages(id)
    }

    private fun decode(json: String): DocumentDto = ApiJson.decodeFromString(DocumentDto.serializer(), json)

    private fun toPending(u: Upload) = PendingUpload(
        documentId = u.document_id,
        stagedPath = u.staged_path,
        thumbPath = u.thumb_path,
        filename = u.filename,
        title = u.title,
        mimeType = u.mime_type,
        fileType = u.file_type,
        sizeBytes = u.size_bytes,
        sha256 = u.sha256,
        pageCount = u.page_count?.toInt(),
        categoryIds = u.category_ids.split(",").filter { it.isNotBlank() },
        uploadId = u.upload_id,
        partSize = u.part_size,
        partCount = u.part_count?.toInt(),
        partsDone = u.parts_done.split(",").mapNotNull { it.toIntOrNull() }.toSet(),
        state = UploadState.of(u.state),
        errorCode = u.error_code,
        createdAt = u.created_at,
    )
}

/** What a card shows, as searchable text: summary, key points, tags, filename, type. */
internal fun cardBody(doc: DocumentDto): String = buildString {
    doc.summary?.let { append(it).append('\n') }
    doc.keyPoints.forEach { append(it.text).append('\n') }
    doc.tags.forEach { append(it.name).append(' ') }
    append('\n').append(doc.originalFilename)
    doc.docType?.let { append(' ').append(it) }
}
