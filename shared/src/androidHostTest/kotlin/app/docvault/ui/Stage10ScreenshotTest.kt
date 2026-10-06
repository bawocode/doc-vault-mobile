package app.docvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.data.ask.CheckedDocumentDto
import app.docvault.data.ask.CitationDto
import app.docvault.data.ask.ScopeDto
import app.docvault.data.ask.SegmentDto
import app.docvault.data.research.NoteDto
import app.docvault.data.research.ResearchDto
import app.docvault.data.research.ResearchPartDto
import app.docvault.data.research.ResearchReportDto
import app.docvault.data.research.ResearchSourceDto
import app.docvault.data.research.SimilarDocumentDto
import app.docvault.data.research.SimilarListDto
import app.docvault.ui.research.NotesContent
import app.docvault.ui.research.NotesState
import app.docvault.ui.research.ResearchContent
import app.docvault.ui.research.ResearchState
import app.docvault.ui.research.SimilarContent
import app.docvault.ui.research.SimilarState
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for Stage 10 (SCR-p32 progress, p33 report, p34 failed, notes, similar). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Stage10ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    private val lease = CheckedDocumentDto("d1", "Lease Agreement — Flat 4B")
    private val subs = listOf("How much is the rent and when is it due?", "How much is the deposit and how is it protected?", "When is the deposit returned?")
    private val base = ResearchDto(
        "r1", "What does my lease say about rent and the deposit?", ScopeDto.All, "writing", "write", subs, 1, 11,
        listOf(lease, CheckedDocumentDto("d2", "Tenancy deposit certificate")), 95, createdAt = "2026-10-06T10:00:00Z",
    )
    private fun cite(i: Int, page: Int) = CitationDto(i, "c$i", "d1", lease.title, page, "…", listOf("Rent"), listOf(0, 40))
    private fun part(h: String, text: String, i: Int, page: Int) = ResearchPartDto(h, "complete", listOf(SegmentDto("text", text), SegmentDto("cite", index = i)), listOf(cite(i, page)))
    private val report = ResearchReportDto(
        overview = part("Overview", "Rent is £1,250 a month, due on the 1st, and a £1,500 deposit is held in a protection scheme.", 1, 2),
        sections = listOf(
            part(subs[0], "The rent is £1,250 per month, payable on the first day of each month.", 1, 2),
            part(subs[1], "A deposit of £1,500 is held in a government-backed protection scheme.", 3, 3),
            ResearchPartDto(subs[2], "not_found"),
        ),
        sources = listOf(ResearchSourceDto("d1", lease.title, 2)),
    )

    @Test fun progress() = snap("research_progress") { ResearchContent(ResearchState(base), {}, {}, {}, {}, {}, {}, {}, {}) }

    @Test fun report() = snap("research_report") {
        ResearchContent(ResearchState(base.copy(status = "complete", step = "verify", sectionsDone = 3, etaSeconds = 0, report = report, completedAt = "2026-10-06T10:04:00Z")), {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun reportDark() = snap("research_report_dark", dark = true) {
        ResearchContent(ResearchState(base.copy(status = "complete", step = "verify", sectionsDone = 3, report = report, noteId = "n1", completedAt = "2026-10-06T10:04:00Z")), {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun failed() = snap("research_failed") {
        ResearchContent(ResearchState(base.copy(status = "failed", errorCode = "AI_PROVIDER_UNAVAILABLE", etaSeconds = null)), {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun notes() = snap("research_notes") {
        NotesContent(
            NotesState(listOf(NoteDto("n1", "r1", base.question, "Rent is £1,250 a month, due on the 1st. (Lease Agreement — Flat 4B, p. 2)…", listOf(lease), "2026-10-06T10:05:00Z"))),
            {}, {}, {}, {},
        )
    }

    @Test fun similar() = snap("similar_documents") {
        SimilarContent(SimilarState(SimilarListDto(listOf(SimilarDocumentDto("d2", "Tenancy deposit certificate", 0.82)), "ok")), lease.title, emptyMap(), {}, {})
    }
}
