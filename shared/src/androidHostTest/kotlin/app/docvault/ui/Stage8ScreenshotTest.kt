package app.docvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.data.auth.ClosedAccount
import app.docvault.data.auth.MeDto
import app.docvault.data.privacy.ExportDto
import app.docvault.data.privacy.ExportProgressDto
import app.docvault.data.privacy.ShareLinkDto
import app.docvault.ui.profile.AccountClosedScreen
import app.docvault.ui.profile.DeleteAllContent
import app.docvault.ui.profile.DeleteState
import app.docvault.ui.profile.DeleteStep
import app.docvault.ui.profile.ExportContent
import app.docvault.ui.profile.ExportState
import app.docvault.ui.profile.PrivacyContent
import app.docvault.ui.profile.PrivacyState
import app.docvault.ui.profile.ProfileContent
import app.docvault.ui.profile.ProfileState
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for Stage 8 (SCR-p38 Profile, p39 Privacy, p40 Delete all, p41 export and completion). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Stage8ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    private val me = MeDto("u", "bawo@example.com", "Bawo Nelson", "free", 1_200_000_000, null, 44, 2, listOf("email", "google"))
    private val profile = ProfileState(me = me, offlineFiles = 6 to 380_000_000L, lockOn = true)
    private val links = listOf(ShareLinkDto("l1", "d1", "Lease Agreement — Flat 4B", "2026-10-09T09:00:00Z", true, 1, "2026-10-02T09:00:00Z"))
    private fun export(status: String, phase: String, files: Pair<Int, Int>, bytes: Pair<Long, Long>) = ExportDto(
        "e1", status, ExportProgressDto(phase, files.first, files.second, bytes.first, bytes.second),
        if (status == "ready") "https://s3.example/e.zip" else null, if (status == "ready") bytes.second else null,
        if (status == "ready") "2026-10-13T09:41:00Z" else null, null, "2026-10-06T09:30:00Z",
    )

    @Test fun profile() = snap("profile") { ProfileContent(profile, true, "screen lock", {}, {}, {}) }

    @Test fun profileDark() = snap("profile_dark", dark = true) { ProfileContent(profile, true, "screen lock", {}, {}, {}) }

    @Test fun privacy() = snap("privacy") {
        PrivacyContent(PrivacyState(links = links, export = null), {}, {}, {}, {})
    }

    @Test fun exportRunning() = snap("export_running") {
        ExportContent(ExportState(export("running", "packaging", 17 to 44, 460_000_000L to 1_200_000_000L), loading = false), {}, {}, {}, {}, {})
    }

    @Test fun exportReady() = snap("export_ready") {
        ExportContent(ExportState(export("ready", "done", 44 to 44, 1_200_000_000L to 1_200_000_000L), loading = false), {}, {}, {}, {}, {})
    }

    @Test fun deleteAll() = snap("delete_all") {
        DeleteAllContent(DeleteState(me = me, ticked = true, typed = "DELETE"), {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun deleteAllDark() = snap("delete_all_dark", dark = true) {
        DeleteAllContent(DeleteState(me = me), {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun deleteCode() = snap("delete_code") {
        DeleteAllContent(DeleteState(step = DeleteStep.EnterCode("bawo@example.com"), me = me, ticked = true, typed = "DELETE"), {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun accountClosed() = snap("account_closed") { AccountClosedScreen(ClosedAccount("DV-7F3K-2026", "bawo@example.com", 44)) {} }
}
