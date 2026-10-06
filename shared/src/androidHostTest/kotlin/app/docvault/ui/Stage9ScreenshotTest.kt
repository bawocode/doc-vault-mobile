package app.docvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.ui.auth.OnboardingScreen
import app.docvault.ui.profile.NotificationsContent
import app.docvault.ui.profile.NotificationsState
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for Stage 9 (onboarding with native sign-in, notifications settings). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Stage9ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    @Test fun onboardingAllMethods() = snap("onboarding_native") {
        OnboardingScreen(onContinueWithEmail = {}, showGoogle = true, showPasskey = true)
    }

    @Test fun notifications() = snap("notifications") {
        NotificationsContent(NotificationsState(pushConfigured = true, systemAllowed = true), {}, {}, {}, {})
    }

    @Test fun notificationsOffOnPhoneDark() = snap("notifications_off_dark", dark = true) {
        NotificationsContent(NotificationsState(pushConfigured = true, systemAllowed = false), {}, {}, {}, {})
    }
}
