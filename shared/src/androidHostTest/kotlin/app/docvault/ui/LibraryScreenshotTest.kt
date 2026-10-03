package app.docvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.DocumentFailureDto
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.PickedFile
import app.docvault.data.documents.StagedFile
import app.docvault.data.documents.UploadProgress
import app.docvault.ui.library.AddPickerScreen
import app.docvault.ui.library.AddPickerState
import app.docvault.ui.library.CardModel
import app.docvault.ui.library.DocumentCard
import app.docvault.ui.library.PickItem
import app.docvault.ui.library.buildCards
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for the Stage 2 card states (DS-4) and the Add-Picker (SCR-p19). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h1400dp-xxhdpi")
class LibraryScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    private fun doc(id: String, title: String, status: String, stage: String, pages: Int? = 9, failure: String? = null, ocr: Boolean = false, type: String = "pdf") = DocumentDto(
        id = id, title = title, titleSource = "filename", originalFilename = "$title.$type", fileType = type,
        mimeType = "application/pdf", sizeBytes = 1_843_200, sha256 = id.repeat(64).take(64), pageCount = pages,
        status = status, stage = stage, failure = failure?.let { DocumentFailureDto("read", it) }, ocr = ocr,
        summaryStatus = "pending", indexStatus = "lexical", categoryIds = if (status == "ready") listOf("c1") else emptyList(),
        createdAt = "2026-09-28T10:00:00.000Z", updatedAt = "2026-09-28T10:00:00.000Z",
    )

    private val cards: List<CardModel> = buildCards(
        docs = listOf(
            doc("b", "Payslip — September 2026", "processing", "read", pages = 1),
            doc("c", "Bank statement", "processing", "summarise", pages = 4),
            doc("d", "Old tax return", "failed", "read", pages = null, failure = "PDF_ENCRYPTED"),
            doc("e", "Android Device Manual", "ready", "done", pages = 86, ocr = true),
            doc("f", "Q3 Project Report", "ready", "done", pages = 24, type = "docx"),
        ),
        uploads = listOf(
            PendingUpload("a", "/s", null, "Lease Agreement — Flat 4B.pdf", "Lease Agreement — Flat 4B", "application/pdf", "pdf",
                1_843_200, "a".repeat(64), 9, emptyList(), "u", 5_242_880, 1, createdAt = 2),
        ),
        uploadProgress = mapOf("a" to UploadProgress(847_872)),
        live = emptyMap(),
        categories = listOf(CategoryDto("c1", "Work", "work", "briefcase", null, 0, 2)),
    )

    @Composable
    private fun Feed(selecting: Boolean = false) {
        Column(
            Modifier.fillMaxSize().background(DocVaultTheme.colors.bgCanvas).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            cards.forEach { DocumentCard(it, selecting = selecting, selected = selecting && it.id in setOf("e", "f")) }
        }
    }

    @Test fun cardStates() = snap("library_cards") { Feed() }

    @Test fun cardStatesDark() = snap("library_cards_dark", dark = true) { Feed() }

    @Test fun selectMode() = snap("library_select") { Feed(selecting = true) }

    @Test fun addPicker() = snap("add_picker") {
        val file = { name: String -> PickedFile("content://x/$name", name, null, "application/pdf") }
        AddPickerScreen(
            state = AddPickerState(
                items = listOf(
                    PickItem("1", file("Lease Agreement — Flat 4B.pdf"), "pdf", StagedFile("/1", 1_800_000, "1".repeat(64), 9, null)),
                    PickItem("2", file("Payslip — September 2026.pdf"), "pdf", StagedFile("/2", 212_000, "2".repeat(64), 1, null)),
                    PickItem("3", file("Employment Contract.pdf"), "pdf", StagedFile("/3", 3_100_000, "3".repeat(64), 18, null),
                        duplicateOf = doc("x", "Employment Contract", "ready", "done").copy(createdAt = "2026-09-14T08:00:00.000Z")),
                ),
            ),
            categories = listOf(
                CategoryDto("c1", "Work", "work", "briefcase", null, 0, 2),
                CategoryDto("c2", "Finance", "finance", "wallet", null, 1, 0),
                CategoryDto("c3", "Personal", "personal", "home", null, 2, 0),
            ),
            onAddMore = {}, onRemove = {}, onCategory = {}, onConfirm = {}, onCancel = {},
        )
    }
}
