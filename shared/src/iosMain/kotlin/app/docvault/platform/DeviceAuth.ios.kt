@file:OptIn(ExperimentalForeignApi::class)

package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@Composable
actual fun rememberDeviceAuth(): DeviceAuth = remember {
    object : DeviceAuth {
        // Device-owner policy: Face ID / Touch ID, falling back to the passcode.
        override val available: Boolean
            get() = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)
        override val label: String
            get() = LAContext().let { it.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null); if (it.biometryType == LABiometryTypeFaceID) "Face ID" else "Touch ID or passcode" }

        override suspend fun authenticate(title: String, subtitle: String): AuthOutcome {
            val ctx = LAContext()
            if (!ctx.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)) return AuthOutcome.Unavailable
            return suspendCancellableCoroutine { cont ->
                ctx.evaluatePolicy(LAPolicyDeviceOwnerAuthentication, localizedReason = subtitle.ifEmpty { title }) { ok, _ ->
                    dispatch_async(dispatch_get_main_queue()) {
                        if (cont.isActive) cont.resume(if (ok) AuthOutcome.Success else AuthOutcome.Cancelled)
                    }
                }
                cont.invokeOnCancellation { ctx.invalidate() }
            }
        }
    }
}

private fun topController(): UIViewController? {
    var vc = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}

@Composable
actual fun rememberShareText(): (String) -> Unit = remember {
    { text ->
        val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
        topController()?.presentViewController(sheet, animated = true, completion = null)
    }
}
