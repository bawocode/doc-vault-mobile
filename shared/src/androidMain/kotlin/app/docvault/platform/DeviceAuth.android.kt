package app.docvault.platform

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

// WEAK | DEVICE_CREDENTIAL is the one combination BiometricPrompt supports from API 28 up.
private const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

private tailrec fun Context.activity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
actual fun rememberDeviceAuth(): DeviceAuth {
    val context = LocalContext.current
    return remember(context) {
        object : DeviceAuth {
            override val available: Boolean
                get() = BiometricManager.from(context).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS
            override val label = "fingerprint, face or screen lock"

            override suspend fun authenticate(title: String, subtitle: String): AuthOutcome {
                val activity = context.activity() ?: return AuthOutcome.Unavailable
                if (!available) return AuthOutcome.Unavailable
                return suspendCancellableCoroutine { cont ->
                    val prompt = BiometricPrompt(
                        activity,
                        ContextCompat.getMainExecutor(activity),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                if (cont.isActive) cont.resume(AuthOutcome.Success)
                            }
                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                if (cont.isActive) cont.resume(AuthOutcome.Cancelled)
                            }
                            // onAuthenticationFailed: one bad attempt; the prompt stays open for another.
                        },
                    )
                    prompt.authenticate(
                        BiometricPrompt.PromptInfo.Builder()
                            .setTitle(title)
                            .setSubtitle(subtitle)
                            .setAllowedAuthenticators(ALLOWED)
                            .build(),
                    )
                    cont.invokeOnCancellation { prompt.cancelAuthentication() }
                }
            }
        }
    }
}

@Composable
actual fun rememberShareText(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { text ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            val chooser = Intent.createChooser(send, null)
            if (context.activity() == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }
    }
}
