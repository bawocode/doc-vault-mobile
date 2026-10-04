package app.docvault.data.search

import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.SearchFilters

/**
 * On-device keyword search (ADR-0002 Mode A, local part): FTS5 over card text and the page text of
 * documents opened in the last 30 days. Works offline (OFF-1/3).
 */
class LocalSearch(private val store: SearchStore, private val library: LibraryStore) {
    data class Result(val doc: DocumentDto, val row: SearchRow)

    suspend fun search(query: String, filters: SearchFilters, limit: Int = 50): List<Result> {
        val fts = ftsQuery(query) ?: return emptyList()
        val cards = store.searchCards(fts, limit * 2)
        val pages = store.searchPages(fts, limit * 4)
        val bestPage = pages.groupBy { it.documentId }.mapValues { (_, hits) -> hits.minBy { it.rank } }
        // bm25: lower is better. A document's rank is its best card or page rank.
        val rank = HashMap<String, Double>()
        fun keepBest(id: String, r: Double) { rank[id] = rank[id]?.let { minOf(it, r) } ?: r }
        cards.forEach { keepBest(it.documentId, it.rank) }
        bestPage.values.forEach { keepBest(it.documentId, it.rank) }
        val out = mutableListOf<Result>()
        for ((id, _) in rank.entries.sortedBy { it.value }) {
            val doc = library.document(id) ?: continue
            if (doc.status == "deleting" || !filters.accepts(doc)) continue
            out += Result(doc, SearchRow(id, HitSource.Local, bestPage[id]?.let(::passage)))
            if (out.size >= limit) break
        }
        return out
    }

    private fun passage(hit: PageHit): Passage {
        val snippet = Snippets.parse(hit.snippet)
        return Passage(hit.page, emptyList(), snippet, Snippets.locate(hit.text, Snippets.words(snippet)))
    }

    companion object {
        /**
         * FTS5 query for type-ahead: every word must match, the last one as a prefix ("notice per" finds
         * "notice period"). Words are quoted so FTS5 syntax in the input is treated as text.
         */
        fun ftsQuery(input: String): String? {
            val words = input.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return null
            return words.mapIndexed { i, w ->
                val quoted = "\"" + w.replace("\"", "\"\"") + "\""
                if (i == words.lastIndex) "$quoted*" else quoted
            }.joinToString(" ")
        }
    }
}
