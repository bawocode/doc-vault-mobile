package app.docvault.ui.library

import app.docvault.testing.doc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryViewTest {
    private val lease = doc("lease", createdAt = "2026-10-01T09:00:00.000Z").copy(title = "Lease", sizeBytes = 900, favouritedAt = "2026-10-05T09:00:00Z", lastOpenedAt = "2026-10-06T08:00:00Z")
    private val bill = doc("bill", createdAt = "2026-10-03T09:00:00.000Z", ocr = true).copy(title = "gas bill", sizeBytes = 300, lastOpenedAt = "2026-10-07T08:00:00Z")
    private val cv = doc("cv", createdAt = "2026-10-02T09:00:00.000Z").copy(title = "CV", fileType = "docx", sizeBytes = 5_000)
    private val all = listOf(lease, bill, cv)

    @Test fun sortsEachWay() {
        fun ids(s: LibrarySort) = LibraryView(s).apply(all, emptySet()).map { it.id }
        assertEquals(listOf("bill", "cv", "lease"), ids(LibrarySort.Newest))
        assertEquals(listOf("lease", "cv", "bill"), ids(LibrarySort.Oldest))
        assertEquals(listOf("bill", "lease", "cv"), ids(LibrarySort.RecentlyOpened), "never-opened last")
        assertEquals(listOf("cv", "bill", "lease"), ids(LibrarySort.Name), "case-insensitive")
        assertEquals(listOf("cv", "lease", "bill"), ids(LibrarySort.Largest))
    }

    @Test fun filtersCombine_typesAreEitherOr() {
        fun ids(vararg f: LibraryFilter, notes: Set<String> = emptySet()) = LibraryView(filters = f.toSet()).apply(all, notes).map { it.id }.toSet()
        assertEquals(setOf("lease"), ids(LibraryFilter.Favourites))
        assertEquals(setOf("bill"), ids(LibraryFilter.Scanned))
        assertEquals(setOf("cv"), ids(LibraryFilter.HasNotes, notes = setOf("cv")))
        assertEquals(setOf("lease", "bill", "cv"), ids(LibraryFilter.Pdf, LibraryFilter.Word))
        assertEquals(setOf("bill"), ids(LibraryFilter.Pdf, LibraryFilter.Scanned))
        assertTrue(ids(LibraryFilter.Word, LibraryFilter.Favourites).isEmpty())
    }

    @Test fun rememberedAsText_unknownValuesIgnored() {
        val v = LibraryView(LibrarySort.Name, setOf(LibraryFilter.Favourites, LibraryFilter.Pdf))
        assertEquals(v, LibraryView.decode(v.encode()))
        assertEquals(LibraryView(), LibraryView.decode(null))
        assertEquals(LibraryView(filters = setOf(LibraryFilter.Scanned)), LibraryView.decode("Bogus|Scanned,Nope"))
    }

    @Test fun continueReadingIsOpenedReadyDocumentsMostRecentFirst() {
        assertEquals(listOf("bill", "lease"), LibraryView.recentlyOpened(all).map { it.id })
    }
}
