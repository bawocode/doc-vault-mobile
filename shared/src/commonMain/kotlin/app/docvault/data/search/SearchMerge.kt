package app.docvault.data.search

/**
 * Search merge (ADR-0002, SRCH-2): pure functions that add results to what is already on screen without
 * ever moving a row that is visible. Local keyword rows render first; server keyword rows append below
 * them; meaning-based rows append under the "Related by meaning" divider. A document appears once, in
 * the first position it was shown.
 */
object SearchMerge {
    /** Server keyword results: append unseen documents; fill a passage only where a row had none. */
    fun mergeServerKeyword(current: SearchList, server: List<SearchRow>): SearchList {
        val byId = server.associateBy { it.documentId }
        val upgraded = current.keyword.map { row ->
            val s = byId[row.documentId]
            if (row.passage == null && s?.passage != null) row.copy(passage = s.passage) else row
        }
        val shown = current.ids
        val appended = server.filter { it.documentId !in shown }
        // A related row the server now finds by keyword stays where it is (no jump).
        return current.copy(keyword = upgraded + appended)
    }

    /** Meaning-based results (Stage 5): only documents not already shown, below the divider. */
    fun mergeRelated(current: SearchList, related: List<SearchRow>): SearchList {
        val shown = current.ids
        return current.copy(related = current.related + related.filter { it.documentId !in shown }.distinctBy { it.documentId })
    }
}
