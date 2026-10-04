package app.docvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.DocumentTagDto
import app.docvault.data.documents.KeyPointDto
import app.docvault.data.documents.SuggestionDto
import app.docvault.ui.library.DocumentCard
import app.docvault.ui.library.buildCards
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for Stage 4: DocumentCard / Ready with summary, key points, tags and the review prompt (DS-4). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Stage4ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    private val cats = listOf(CategoryDto("c1", "Work", "work", "folder", null, 0, 1), CategoryDto("c2", "Finance", "finance", "folder", null, 1, 0))

    private fun doc(id: String, title: String, review: Boolean) = DocumentDto(
        id = id, title = title, titleSource = "ai", originalFilename = "$title.docx", fileType = "docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document", sizeBytes = 900_000,
        sha256 = id.repeat(64).take(64), pageCount = 24, status = "ready", stage = "done",
        summary = "Status report for the Atlas platform migration: 82 % of services moved and launch moved to 14 Nov 2026.",
        keyPoints = listOf(KeyPointDto("Launch date is now 14 Nov 2026", 3), KeyPointDto("Data-layer migration ran two weeks late", 7), KeyPointDto("Spend is 6 % under forecast", 11)),
        summaryStatus = "done", indexStatus = "lexical", categoryIds = listOf("c1"),
        tags = listOf("atlas", "migration", "status", "q3").mapIndexed { i, n -> DocumentTagDto("t$i", n, "ai", !review) },
        suggestion = if (review) SuggestionDto("pending", "c2", "Finance") else SuggestionDto("accepted", "c1", "Work"),
        createdAt = "2026-09-28T10:00:00.000Z", updatedAt = "2026-09-28T10:00:00.000Z",
    )

    @Composable
    private fun Cards() = Column(Modifier.fillMaxSize().background(DocVaultTheme.colors.bgCanvas).padding(20.dp)) {
        buildCards(listOf(doc("a", "Q3 Project Report", review = false)), emptyList(), emptyMap(), emptyMap(), cats).forEach { DocumentCard(it) }
        Column(Modifier.padding(top = 12.dp)) {
            buildCards(listOf(doc("b", "Atlas budget review", review = true)), emptyList(), emptyMap(), emptyMap(), cats).forEach { DocumentCard(it) }
        }
    }

    @Test fun readyCardWithSummary() = snap("card_ready_summary") { Cards() }

    @Test fun readyCardWithSummaryDark() = snap("card_ready_summary_dark", dark = true) { Cards() }
}
