package app.docvault.data.documents

/** Document types the filters sheet offers (SCR-p15); `scanned` means OCR'd documents. */
enum class DocType(val key: String, val label: String) { Pdf("pdf", "PDF"), Docx("docx", "Word"), Scanned("scanned", "Scanned") }

/**
 * Search filters, applied inside both the local and the server query (SRCH-3). Dates are ISO-8601
 * instants (inclusive from, exclusive to), matching `GET /v1/search/lexical`.
 */
data class SearchFilters(
    val categoryIds: Set<String> = emptySet(),
    val tagIds: Set<String> = emptySet(),
    val types: Set<DocType> = emptySet(),
    val addedFrom: String? = null,
    val addedTo: String? = null,
) {
    val count: Int
        get() = listOf(categoryIds.isNotEmpty(), tagIds.isNotEmpty(), types.isNotEmpty(), addedFrom != null || addedTo != null).count { it }

    /** The same rules the server applies, for filtering local results. */
    fun accepts(doc: DocumentDto): Boolean {
        if (categoryIds.isNotEmpty() && doc.categoryIds.none { it in categoryIds }) return false
        if (tagIds.isNotEmpty() && doc.tags.none { it.id in tagIds }) return false
        if (types.isNotEmpty()) {
            val typeOk = types.any { t -> if (t == DocType.Scanned) doc.ocr else doc.fileType == t.key }
            if (!typeOk) return false
        }
        // ISO-8601 UTC instants with the same format compare correctly as strings.
        if (addedFrom != null && doc.createdAt < addedFrom) return false
        if (addedTo != null && doc.createdAt >= addedTo) return false
        return true
    }
}
