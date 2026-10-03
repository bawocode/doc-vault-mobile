package app.docvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.ui.auth.BannerText
import app.docvault.ui.auth.AuthCopy
import app.docvault.ui.auth.CodeContent
import app.docvault.ui.auth.CodeViewModel
import app.docvault.ui.auth.OnboardingScreen
import app.docvault.ui.auth.SignInContent
import app.docvault.ui.auth.SignInViewModel
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Visual baselines for the Stage 1 screens (acceptance criteria Stage 1 #5), rendered at the design's
 * reference size (390 × 844 pt). `recordRoborazziAndroidHostTest` writes the baselines;
 * `verifyRoborazziAndroidHostTest` fails on any visual change. Compare against SCR-p6–8.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class AuthScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    @Test fun onboarding() = snap("onboarding") { OnboardingScreen(onContinueWithEmail = {}) }

    @Test fun onboardingDark() = snap("onboarding_dark", dark = true) { OnboardingScreen(onContinueWithEmail = {}) }

    @Test fun signInEmpty() = snap("signin_empty") {
        SignInContent(SignInViewModel.State(), FocusRequester(), {}, {}, {}, {})
    }

    @Test fun signInInvalidEmail() = snap("signin_invalid_email") {
        SignInContent(SignInViewModel.State(email = "bawo@example", emailError = AuthCopy.EMAIL_INVALID), FocusRequester(), {}, {}, {}, {})
    }

    @Test fun signInSending() = snap("signin_sending") {
        SignInContent(SignInViewModel.State(email = "bawo@example.com", sending = true), FocusRequester(), {}, {}, {}, {})
    }

    @Test fun codeWrong() = snap("code_wrong") {
        CodeContent(
            CodeViewModel.State(
                email = "bawo@example.com",
                code = "123456",
                banner = BannerText("That code didn't work.", "Check the latest email or send a new code."),
                resendIn = 21,
            ),
            FocusRequester(), {}, {}, {}, {},
        )
    }

    @Test fun codeVerifyingDark() = snap("code_verifying_dark", dark = true) {
        CodeContent(CodeViewModel.State(email = "bawo@example.com", code = "123456", verifying = true), FocusRequester(), {}, {}, {}, {})
    }
}
