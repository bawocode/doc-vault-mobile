package app.docvault.ui.library

import app.docvault.data.documents.DocumentDto

enum class LibrarySort(val label: String) {
    Newest("Newest added"), Oldest("Oldest added"), RecentlyOpened("Recently opened"), Name("Name A–Z"), Largest("Largest"),
}

enum class LibraryFilter(val label: String) { Favourites("Favourites"), HasNotes("Has notes"), Pdf("PDF"), Word("Word"), Scanned("Scanned") }

/** How the Library is sorted and filtered; remembered on this phone. */
data class LibraryView(val sort: LibrarySort = LibrarySort.Newest, val filters: Set<LibraryFilter> = emptySet()) {
    val isDefault: Boolean get() = sort == LibrarySort.Newest && filters.isEmpty()

    fun encode() = "${sort.name}|${filters.joinToString(",") { it.name }}"

    /**
     * Applies the view to synced documents. Filters combine with AND, except PDF and Word, which
     * combine with each other (either type).
     */
    fun apply(docs: List<DocumentDto>, withNotes: Set<String>): List<DocumentDto> {
        val types = filters.filter { it == LibraryFilter.Pdf || it == LibraryFilter.Word }
        val kept = docs.filter { d ->
            (LibraryFilter.Favourites !in filters || d.favouritedAt != null) &&
                (LibraryFilter.HasNotes !in filters || d.id in withNotes) &&
                (LibraryFilter.Scanned !in filters || d.ocr) &&
                (types.isEmpty() || types.any { (it == LibraryFilter.Pdf && d.fileType == "pdf") || (it == LibraryFilter.Word && d.fileType == "docx") })
        }
        return when (sort) {
            LibrarySort.Newest -> kept.sortedByDescending { it.createdAt }
            LibrarySort.Oldest -> kept.sortedBy { it.createdAt }
            LibrarySort.RecentlyOpened -> kept.sortedWith(compareByDescending<DocumentDto> { it.lastOpenedAt ?: "" }.thenByDescending { it.createdAt })
            LibrarySort.Name -> kept.sortedBy { it.title.lowercase() }
            LibrarySort.Largest -> kept.sortedByDescending { it.sizeBytes }
        }
    }

    companion object {
        fun decode(s: String?): LibraryView {
            if (s.isNullOrBlank()) return LibraryView()
            val (sort, filters) = s.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            return LibraryView(
                LibrarySort.entries.firstOrNull { it.name == sort } ?: LibrarySort.Newest,
                filters.split(',').mapNotNull { f -> LibraryFilter.entries.firstOrNull { it.name == f } }.toSet(),
            )
        }

        /** "Continue reading": documents opened before, most recent first. */
        fun recentlyOpened(docs: List<DocumentDto>, limit: Int = 8): List<DocumentDto> =
            docs.filter { it.lastOpenedAt != null && it.status == "ready" }.sortedByDescending { it.lastOpenedAt }.take(limit)
    }
}
