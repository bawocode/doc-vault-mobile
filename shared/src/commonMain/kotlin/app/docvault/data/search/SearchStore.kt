package app.docvault.data.search

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.docvault.data.viewer.LayoutPage
import app.docvault.db.DocVaultDatabase

data class CardHit(val documentId: String, val rank: Double)
data class PageHit(val documentId: String, val page: Int, val text: String, val snippet: String, val rank: Double)
data class CachedFile(
    val documentId: String,
    val viewPath: String,
    val layoutPath: String?,
    val sizeBytes: Long,
    val sourceVersion: String,
    val lastOpenedAt: Long,
)

/** On-device search index, viewer file cache and recent searches (ADR-0002/0003/0011). */
interface SearchStore {
    suspend fun searchCards(ftsQuery: String, limit: Int): List<CardHit>
    suspend fun searchPages(ftsQuery: String, limit: Int): List<PageHit>
    suspend fun indexPages(documentId: String, pages: List<LayoutPage>)
    suspend fun cachedFile(documentId: String): CachedFile?
    suspend fun saveCachedFile(file: CachedFile, now: Long)
    suspend fun touchCachedFile(documentId: String, now: Long)
    suspend fun cachedFiles(): List<CachedFile>
    /** Drops the cache row and the document's page text. */
    suspend fun removeCachedFile(documentId: String)
    suspend fun cachedDocumentCount(): Long
    suspend fun addRecentSearch(query: String, now: Long)
    suspend fun recentSearches(): List<String>
    suspend fun wasSuggestionPrompted(documentId: String): Boolean
    suspend fun markSuggestionPrompted(documentId: String, now: Long)
}

class SqlSearchStore(private val db: DocVaultDatabase) : SearchStore {
    private val q get() = db.searchQueries

    override suspend fun searchCards(ftsQuery: String, limit: Int) =
        q.searchCards(ftsQuery, limit.toLong()).awaitAsList().mapNotNull { r -> r.document_id?.let { CardHit(it, r.rank) } }

    override suspend fun searchPages(ftsQuery: String, limit: Int) =
        q.searchPages(ftsQuery, limit.toLong()).awaitAsList().mapNotNull { r ->
            val id = r.document_id ?: return@mapNotNull null
            PageHit(id, r.page_no?.toIntOrNull() ?: 1, r.text.orEmpty(), r.snip.orEmpty(), r.rank)
        }

    override suspend fun indexPages(documentId: String, pages: List<LayoutPage>) {
        db.transaction {
            q.deletePages(documentId)
            pages.forEach { q.insertPage(documentId, it.n.toString(), it.text) }
        }
    }

    override suspend fun cachedFile(documentId: String) = q.cachedFile(documentId).awaitAsOneOrNull()?.let {
        CachedFile(it.document_id, it.view_path, it.layout_path, it.size_bytes, it.source_version, it.last_opened_at)
    }

    override suspend fun saveCachedFile(file: CachedFile, now: Long) {
        q.upsertCachedFile(file.documentId, file.viewPath, file.layoutPath, file.sizeBytes, file.sourceVersion, now, now)
    }

    override suspend fun touchCachedFile(documentId: String, now: Long) {
        q.touchCachedFile(now, documentId)
    }

    override suspend fun cachedFiles() = q.allCachedFiles().awaitAsList().map {
        CachedFile(it.document_id, it.view_path, it.layout_path, it.size_bytes, it.source_version, it.last_opened_at)
    }

    override suspend fun removeCachedFile(documentId: String) {
        db.transaction {
            q.deleteCachedFile(documentId)
            q.deletePages(documentId)
        }
    }

    override suspend fun cachedDocumentCount(): Long = q.cachedDocumentCount().awaitAsOne()

    override suspend fun addRecentSearch(query: String, now: Long) {
        db.transaction {
            q.addRecentSearch(query, now)
            q.trimRecentSearches()
        }
    }

    override suspend fun recentSearches(): List<String> = q.recentSearches().awaitAsList()

    override suspend fun wasSuggestionPrompted(documentId: String): Boolean =
        db.promptsQueries.wasPrompted(documentId).awaitAsOne() > 0

    override suspend fun markSuggestionPrompted(documentId: String, now: Long) {
        db.promptsQueries.markPrompted(documentId, now)
    }
}
