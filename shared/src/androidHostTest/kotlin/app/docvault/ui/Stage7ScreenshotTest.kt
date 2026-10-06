package app.docvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.data.ask.ConversationDto
import app.docvault.data.ask.ScopeDto
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.UploadProgress
import app.docvault.data.documents.UploadState
import app.docvault.ui.ask.AskHomeContent
import app.docvault.ui.ask.AskHomeState
import app.docvault.ui.ask.SavedConversation
import app.docvault.ui.library.OfflineQueueContent
import app.docvault.ui.library.QueueItem
import app.docvault.ui.library.QueueState
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for Stage 7 (SCR-p42 Waiting to upload, p43 Ask offline). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Stage7ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    private val finance = CategoryDto("c2", "Finance", "finance", "wallet", null, 1, 12)
    private fun upload(id: String, title: String, size: Long, pages: Int, cats: List<String>, parts: Set<Int> = emptySet()) = PendingUpload(
        documentId = id, stagedPath = "/s/$id", thumbPath = null, filename = "$title.pdf", title = title, mimeType = "application/pdf",
        fileType = "pdf", sizeBytes = size, sha256 = id.repeat(64).take(64), pageCount = pages, categoryIds = cats,
        uploadId = if (parts.isEmpty()) null else "u-$id", partSize = 5_242_880 / 24, partCount = 24, partsDone = parts,
        state = UploadState.Queued, createdAt = 1,
    )
    private val queue = QueueState(
        items = listOf(
            QueueItem(upload("d1", "Lease Agreement — Flat 4B", 1_887_436, 9, listOf("c2"), parts = setOf(1, 2, 3)), UploadProgress(229_376, waitingForNetwork = true)),
            QueueItem(upload("d2", "Payslip — September 2026", 217_088, 1, emptyList()), UploadProgress(0, waitingForNetwork = true)),
        ),
        categories = listOf(finance), online = false, uploadOnMobileData = false,
    )

    @Test fun offlineQueue() = snap("offline_queue") { OfflineQueueContent(queue, {}, { _, _ -> }, { _, _ -> }, {}, {}) }

    @Test fun offlineQueueDark() = snap("offline_queue_dark", dark = true) { OfflineQueueContent(queue, {}, { _, _ -> }, { _, _ -> }, {}, {}) }

    @Test fun queueWaitingForWifi() = snap("offline_queue_wifi") {
        OfflineQueueContent(
            queue.copy(online = true, items = queue.items.map { it.copy(progress = it.progress?.copy(waitingForNetwork = false, waitingForWifi = true)) }),
            {}, { _, _ -> }, { _, _ -> }, {}, {},
        )
    }

    @Test fun askConnectionRequired() = snap("ask_offline") {
        AskHomeContent(
            AskHomeState(
                offline = true,
                saved = listOf(
                    SavedConversation(ConversationDto("k1", ScopeDto.category("c2"), "What's my excess and when does the policy renew?", "2026-10-06T09:00:00.000Z", "2026-10-06T09:00:00.000Z"), 3),
                    SavedConversation(ConversationDto("k2", ScopeDto.All, "How do I force-restart the Nova X2?", "2026-09-28T10:00:00.000Z", "2026-09-28T10:00:00.000Z"), 2),
                ),
            ),
            emptyList(), listOf(finance), {}, {}, {}, {},
        )
    }
}
