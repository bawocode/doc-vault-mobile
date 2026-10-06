package app.docvault.testing

import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.LocalFiles
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.PickedFile
import app.docvault.data.documents.StagedFile
import app.docvault.data.documents.SyncResponseDto
import app.docvault.data.documents.UploadState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory LibraryStore with the same semantics as SqlLibraryStore. */
class FakeLibraryStore : LibraryStore {
    val docs = MutableStateFlow<Map<String, DocumentDto>>(emptyMap())
    val cats = MutableStateFlow<Map<String, CategoryDto>>(emptyMap())
    val ups = MutableStateFlow<Map<String, PendingUpload>>(emptyMap())
    var savedCursor: String? = null
    val pagesApplied = mutableListOf<SyncResponseDto>()

    override fun feed(): Flow<List<DocumentDto>> =
        docs.map { m -> m.values.filter { it.status != "deleting" }.sortedWith(compareByDescending<DocumentDto> { it.createdAt }.thenByDescending { it.id }) }
    override fun categories(): Flow<List<CategoryDto>> = cats.map { it.values.sortedBy { c -> c.sortOrder } }
    override fun uploads(): Flow<List<PendingUpload>> = ups.map { it.values.sortedBy { u -> u.createdAt } }
    override suspend fun cursor() = savedCursor
    override suspend fun saveCursor(cursor: String?) { savedCursor = cursor }
    override suspend fun applySyncPage(page: SyncResponseDto) {
        pagesApplied += page
        docs.value = docs.value + page.documents.associateBy { it.id } - page.tombstones.filter { it.entity == "document" }.map { it.id }.toSet()
        cats.value = cats.value + page.categories.associateBy { it.id } - page.tombstones.filter { it.entity == "category" }.map { it.id }.toSet()
        savedCursor = page.nextCursor
    }
    override suspend fun retainDocuments(ids: Set<String>) { docs.value = docs.value.filterKeys { it in ids } }
    override suspend fun upsert(doc: DocumentDto) { docs.value = docs.value + (doc.id to doc) }
    override suspend fun document(id: String) = docs.value[id]
    override suspend fun remove(id: String) { docs.value = docs.value - id }
    override suspend fun markDeleting(id: String) { docs.value[id]?.let { upsert(it.copy(status = "deleting")) } }
    override suspend fun findBySha(sha256: String) = docs.value.values.firstOrNull { it.sha256 == sha256 && it.status != "deleting" }
    override suspend fun allUploads() = ups.value.values.sortedBy { it.createdAt }
    override suspend fun addUpload(upload: PendingUpload) { ups.value = ups.value + (upload.documentId to upload) }
    override suspend fun upload(id: String) = ups.value[id]
    override suspend fun setUploadSession(id: String, uploadId: String, partSize: Long, partCount: Int) =
        edit(id) { it.copy(uploadId = uploadId, partSize = partSize, partCount = partCount) }
    override suspend fun setPartsDone(id: String, parts: Set<Int>) = edit(id) { it.copy(partsDone = parts) }
    override suspend fun setUploadState(id: String, state: UploadState, errorCode: String?) = edit(id) { it.copy(state = state, errorCode = errorCode) }
    override suspend fun removeUpload(id: String) { ups.value = ups.value - id }
    override suspend fun editPendingUpload(id: String, title: String, categoryIds: List<String>): Boolean {
        val u = ups.value[id] ?: return false
        ups.value = ups.value + (id to u.copy(title = title, categoryIds = categoryIds))
        return u.uploadId == null
    }
    override suspend fun clear() { docs.value = emptyMap(); cats.value = emptyMap(); ups.value = emptyMap(); savedCursor = null }

    private fun edit(id: String, f: (PendingUpload) -> PendingUpload) {
        ups.value[id]?.let { ups.value = ups.value + (id to f(it)) }
    }
}

/** Files as byte arrays in memory. */
class FakeLocalFiles : LocalFiles {
    val contents = mutableMapOf<String, ByteArray>()
    val cache = mutableMapOf<String, ByteArray>()
    val deleted = mutableListOf<String>()
    var stagedFor: (PickedFile) -> StagedFile = { StagedFile("/staged/${it.name}", 10, "00".repeat(32), 1, null) }

    override suspend fun stage(file: PickedFile, documentId: String) = stagedFor(file)
    override suspend fun read(path: String, offset: Long, length: Int): ByteArray =
        contents.getValue(path).copyOfRange(offset.toInt(), offset.toInt() + length)
    override suspend fun delete(path: String) { deleted += path; contents.remove(path) }
    override suspend fun readCache(name: String) = cache[name]
    override suspend fun writeCache(name: String, bytes: ByteArray) { cache[name] = bytes }
    override suspend fun openDocumentFile(documentId: String, name: String): app.docvault.data.documents.FileSink {
        val path = "/viewer/$documentId/$name"
        val buf = mutableListOf<Byte>()
        return object : app.docvault.data.documents.FileSink {
            override suspend fun write(bytes: ByteArray, length: Int) { for (i in 0 until length) buf += bytes[i] }
            override suspend fun close(): String { contents[path] = buf.toByteArray(); return path }
            override suspend fun discard() { buf.clear() }
        }
    }
    override suspend fun readFile(path: String) = contents[path]
    override suspend fun deleteDocumentFiles(documentId: String) { contents.keys.removeAll { it.startsWith("/viewer/$documentId/") } }
    override suspend fun wipe() { contents.clear(); cache.clear() }
}

fun doc(
    id: String,
    status: String = "ready",
    stage: String = "done",
    sha: String = id.padEnd(64, '0').take(64),
    createdAt: String = "2026-10-03T09:00:00.000Z",
    failureCode: String? = null,
    ocr: Boolean = false,
) = DocumentDto(
    id = id, title = "Doc $id", titleSource = "filename", originalFilename = "$id.pdf", fileType = "pdf",
    mimeType = "application/pdf", sizeBytes = 1_843_200, sha256 = sha, pageCount = 9, status = status, stage = stage,
    failure = failureCode?.let { app.docvault.data.documents.DocumentFailureDto("read", it) }, ocr = ocr,
    summaryStatus = "pending", indexStatus = "lexical", createdAt = createdAt, updatedAt = createdAt,
)
