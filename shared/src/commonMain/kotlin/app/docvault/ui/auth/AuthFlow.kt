package app.docvault.ui.auth

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Serializable data object OnboardingRoute
@Serializable data object SignInRoute
@Serializable data class CodeRoute(val email: String)

/** Signed-out navigation: Onboarding → email → code. Signing in swaps the root to the app. */
@Composable
fun AuthFlow() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = OnboardingRoute) {
        composable<OnboardingRoute> {
            val vm = koinViewModel<OnboardingViewModel>()
            val state by vm.state.collectAsStateWithLifecycle()
            val native = app.docvault.platform.rememberNativeAuth(koinInject<app.docvault.di.AppConfig>().googleServerClientId)
            OnboardingScreen(
                onContinueWithEmail = { nav.navigate(SignInRoute) },
                showGoogle = "google" in state.methods && native.google,
                showPasskey = "passkey" in state.methods && native.passkeys,
                busy = state.busy,
                error = state.error,
                onGoogle = { vm.google(native::googleIdToken) },
                onPasskey = { vm.passkey(native::getPasskey) },
            )
        }
        composable<SignInRoute> {
            SignInScreen(
                vm = koinViewModel(),
                onBack = { nav.popBackStack() },
                onCodeSent = { email -> nav.navigate(CodeRoute(email)) },
            )
        }
        composable<CodeRoute> { entry ->
            CodeScreen(vm = koinViewModel(), email = entry.toRoute<CodeRoute>().email, onBack = { nav.popBackStack() })
        }
    }
}
