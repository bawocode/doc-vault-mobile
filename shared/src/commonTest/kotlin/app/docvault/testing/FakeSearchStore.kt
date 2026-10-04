package app.docvault.testing

import app.docvault.data.search.CachedFile
import app.docvault.data.search.CardHit
import app.docvault.data.search.PageHit
import app.docvault.data.search.SearchStore
import app.docvault.data.viewer.LayoutPage

class FakeSearchStore : SearchStore {
    val files = mutableMapOf<String, CachedFile>()
    val pages = mutableMapOf<String, List<LayoutPage>>()
    var cardHits: List<CardHit> = emptyList()
    var pageHits: List<PageHit> = emptyList()
    val recent = ArrayDeque<String>()

    override suspend fun searchCards(ftsQuery: String, limit: Int) = cardHits.take(limit)
    override suspend fun searchPages(ftsQuery: String, limit: Int) = pageHits.take(limit)
    override suspend fun indexPages(documentId: String, pages: List<LayoutPage>) { this.pages[documentId] = pages }
    override suspend fun cachedFile(documentId: String) = files[documentId]
    override suspend fun saveCachedFile(file: CachedFile, now: Long) { files[file.documentId] = file.copy(lastOpenedAt = now) }
    override suspend fun touchCachedFile(documentId: String, now: Long) { files[documentId]?.let { files[documentId] = it.copy(lastOpenedAt = now) } }
    override suspend fun cachedFiles() = files.values.toList()
    override suspend fun removeCachedFile(documentId: String) { files.remove(documentId); pages.remove(documentId) }
    override suspend fun cachedDocumentCount() = files.size.toLong()
    override suspend fun addRecentSearch(query: String, now: Long) { recent.remove(query); recent.addFirst(query); while (recent.size > 5) recent.removeLast() }
    override suspend fun recentSearches() = recent.toList()
    val prompted = mutableSetOf<String>()
    override suspend fun wasSuggestionPrompted(documentId: String) = documentId in prompted
    override suspend fun markSuggestionPrompted(documentId: String, now: Long) { prompted += documentId }
}
