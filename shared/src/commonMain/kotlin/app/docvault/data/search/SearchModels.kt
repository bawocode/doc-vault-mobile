package app.docvault.data.search

/** Where a result row came from (ADR-0002 Mode A). */
enum class HitSource { Local, Server, Related }

/** The passage that matched: shown on the result card, opened in the viewer with a highlight. */
data class Passage(
    val page: Int,
    val headingPath: List<String>,
    val snippet: Snippet,
    /** Page-text char range for the viewer highlight; null when only the page is known. */
    val charRange: IntRange?,
)

data class SearchRow(
    val documentId: String,
    val source: HitSource,
    val passage: Passage?,
    val relatedLabel: String? = null,
)

/** Rows as displayed: keyword rows first, meaning-based rows after the divider (SCR-p14). */
data class SearchList(val keyword: List<SearchRow> = emptyList(), val related: List<SearchRow> = emptyList()) {
    val ids: Set<String> get() = (keyword + related).mapTo(HashSet()) { it.documentId }
}
