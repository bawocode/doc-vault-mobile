package app.docvault.data.highlights

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.docvault.data.remote.ApiJson
import app.docvault.db.DocVaultDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class PendingHighlight(val id: String, val documentId: String, val op: String, val highlight: HighlightDto?, val updatedAt: Long)

interface HighlightStore {
    fun forDocument(documentId: String): Flow<List<HighlightDto>>
    suspend fun upsert(h: HighlightDto)
    suspend fun delete(id: String)
    suspend fun replaceFor(documentId: String, items: List<HighlightDto>)
    suspend fun putPending(p: PendingHighlight)
    suspend fun pending(): List<PendingHighlight>
    suspend fun pendingFor(documentId: String): List<PendingHighlight>
    suspend fun deletePending(p: PendingHighlight)
    suspend fun clear()
    /** Documents with at least one highlight or note (Library filter "Has notes"). */
    fun documentsWithHighlights(): Flow<Set<String>>
}

class SqlHighlightStore(private val db: DocVaultDatabase) : HighlightStore {
    private val q get() = db.highlightsQueries
    private fun decode(json: String) = ApiJson.decodeFromString(HighlightDto.serializer(), json)
    private fun encode(h: HighlightDto) = ApiJson.encodeToString(HighlightDto.serializer(), h)

    override fun forDocument(documentId: String): Flow<List<HighlightDto>> =
        q.highlightsFor(documentId).asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map(::decode) }

    override suspend fun upsert(h: HighlightDto) {
        q.upsertHighlight(h.id, h.documentId, h.page.toLong(), h.startOffset.toLong(), encode(h))
    }

    override suspend fun delete(id: String) {
        q.deleteHighlight(id)
    }

    override suspend fun replaceFor(documentId: String, items: List<HighlightDto>) {
        db.transaction {
            q.deleteHighlightsFor(documentId)
            items.forEach { q.upsertHighlight(it.id, it.documentId, it.page.toLong(), it.startOffset.toLong(), encode(it)) }
        }
    }

    override suspend fun putPending(p: PendingHighlight) {
        q.putHighlightPending(p.id, p.documentId, p.op, p.highlight?.let(::encode) ?: "{}", p.updatedAt)
    }

    private fun row(id: String, doc: String, op: String, json: String, at: Long) =
        PendingHighlight(id, doc, op, if (op == SAVE) decode(json) else null, at)

    override suspend fun pending() = q.highlightPending().awaitAsList().map { row(it.id, it.document_id, it.op, it.json, it.updated_at) }
    override suspend fun pendingFor(documentId: String) =
        q.highlightPendingFor(documentId).awaitAsList().map { row(it.id, it.document_id, it.op, it.json, it.updated_at) }

    override suspend fun deletePending(p: PendingHighlight) {
        q.deleteHighlightPending(p.id, p.updatedAt)
    }

    override fun documentsWithHighlights(): Flow<Set<String>> =
        q.documentsWithHighlights().asFlow().mapToList(Dispatchers.IO).map { it.toSet() }

    override suspend fun clear() {
        q.clearHighlightPending()
        q.clearHighlights()
    }

    companion object {
        const val SAVE = "save"
        const val DELETE = "delete"
    }
}
