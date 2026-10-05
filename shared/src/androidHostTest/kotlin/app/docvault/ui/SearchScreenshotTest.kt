package app.docvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocType
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.SearchFilters
import app.docvault.data.search.HitSource
import app.docvault.data.search.Passage
import app.docvault.data.search.SearchList
import app.docvault.data.search.SearchRow
import app.docvault.data.search.Snippet
import app.docvault.ui.search.SearchContent
import app.docvault.ui.search.SearchState
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for Search (SCR-p14, p16, p17): results, related by meaning, no results, offline. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class SearchScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    private val cats = listOf(CategoryDto("c1", "Work", "work", "briefcase", null, 0, 1), CategoryDto("c2", "Finance", "finance", "wallet", null, 1, 1))

    private fun doc(id: String, title: String, pages: Int, cat: String, type: String = "pdf") = DocumentDto(
        id = id, title = title, titleSource = "filename", originalFilename = "$title.$type", fileType = type, mimeType = "application/pdf",
        sizeBytes = 1_000_000, sha256 = id.repeat(64).take(64), pageCount = pages, status = "ready", stage = "done",
        summaryStatus = "pending", indexStatus = "lexical", categoryIds = listOf(cat),
        createdAt = "2026-09-28T10:00:00.000Z", updatedAt = "2026-09-28T10:00:00.000Z",
    )

    private fun row(id: String, page: Int, heading: String, text: String, vararg words: String): SearchRow {
        val ranges = words.map { w -> text.indexOf(w).let { it until it + w.length } }
        return SearchRow(id, HitSource.Server, Passage(page, listOf(heading), Snippet(text, ranges), 0 until 6))
    }

    private val results = SearchState(
        query = "notice period",
        list = SearchList(
            keyword = listOf(
                row("a", 7, "4 Termination", "…either party may end this agreement by giving 30 days' written notice after the probation period has been completed…", "notice", "period"),
                row("b", 5, "8 Ending the tenancy", "…the tenant must give two months' notice in writing, and the notice period begins on the first day of the following month…", "notice period"),
            ),
        ),
        docs = mapOf("a" to doc("a", "Employment Contract", 18, "c1"), "b" to doc("b", "Lease Agreement — Flat 4B", 9, "c2")),
    )

    @Composable
    private fun Content(state: SearchState, libraryCount: Int = 42) =
        SearchContent(state, cats, libraryCount, {}, {}, {}, {}, {}, autoFocus = false)

    @Test fun keywordResults() = snap("search_results") { Content(results) }

    @Test fun keywordResultsDark() = snap("search_results_dark", dark = true) { Content(results) }

    private val related = results.copy(
        query = "how do I end it early",
        list = SearchList(
            keyword = results.list.keyword.take(1),
            related = listOf(
                SearchRow("c", HitSource.Related, Passage(9, listOf("7 Cancellation"), Snippet("You may cancel this policy at any time by writing to us; cover ends 14 days after we receive your letter.", emptyList()), 0 until 10), "cancellation"),
                SearchRow("b", HitSource.Related, Passage(5, listOf("8 Ending the tenancy"), Snippet("The tenant must give two months' notice in writing to end the tenancy before the fixed term.", emptyList()), 0 until 10), "ending the tenancy"),
            ),
        ),
        docs = results.docs + ("c" to doc("c", "Home Insurance Policy", 12, "c2")),
    )

    @Test fun relatedByMeaning() = snap("search_related") { Content(related) }

    @Test fun relatedByMeaningDark() = snap("search_related_dark", dark = true) { Content(related) }

    @Test fun findingRelated() = snap("search_finding_related") {
        Content(related.copy(list = SearchList(keyword = related.list.keyword), relatedPending = true))
    }

    @Test fun noResultsWithFilters() = snap("search_no_results") {
        Content(SearchState(query = "warranty card", filters = SearchFilters(categoryIds = setOf("c2"), types = setOf(DocType.Pdf)), recent = listOf("notice period", "excess", "force restart")))
    }

    @Test fun offline() = snap("search_offline") {
        Content(results.copy(query = "excess", list = SearchList(keyword = results.list.keyword.take(1)), offline = true), libraryCount = 38)
    }
}
