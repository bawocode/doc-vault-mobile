package app.docvault.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import co.touchlab.kermit.Logger
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
actual fun rememberNativeAuth(googleServerClientId: String?): NativeAuth {
    val context = LocalContext.current
    return remember(context, googleServerClientId) {
        val manager = CredentialManager.create(context)
        object : NativeAuth {
            override val google = !googleServerClientId.isNullOrBlank()
            override val passkeys = true // Android 9+ with Google Play services (the system says if not)

            override suspend fun googleIdToken(nonce: String): NativeResult {
                val activity = context.activity() ?: return NativeResult.Unavailable("no activity")
                val option = GetGoogleIdOption.Builder()
                    .setServerClientId(googleServerClientId!!)
                    .setFilterByAuthorizedAccounts(false)
                    .setNonce(nonce)
                    .build()
                return try {
                    val credential = manager.getCredential(activity, GetCredentialRequest(listOf(option))).credential
                    if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                        NativeResult.Ok(GoogleIdTokenCredential.createFrom(credential.data).idToken)
                    else NativeResult.Unavailable("unexpected credential")
                } catch (e: GetCredentialCancellationException) {
                    NativeResult.Cancelled
                } catch (e: GetCredentialException) {
                    Logger.w { "google sign-in unavailable: ${e.type}" }
                    NativeResult.Unavailable(e.type)
                }
            }

            override suspend fun createPasskey(optionsJson: String): NativeResult {
                val activity = context.activity() ?: return NativeResult.Unavailable("no activity")
                return try {
                    val r = manager.createCredential(activity, CreatePublicKeyCredentialRequest(optionsJson))
                    (r as? CreatePublicKeyCredentialResponse)?.let { NativeResult.Ok(it.registrationResponseJson) }
                        ?: NativeResult.Unavailable("unexpected response")
                } catch (e: CreateCredentialCancellationException) {
                    NativeResult.Cancelled
                } catch (e: CreateCredentialException) {
                    Logger.w { "passkey creation unavailable: ${e.type}" }
                    NativeResult.Unavailable(e.type)
                }
            }

            override suspend fun getPasskey(optionsJson: String): NativeResult {
                val activity = context.activity() ?: return NativeResult.Unavailable("no activity")
                return try {
                    val credential = manager.getCredential(activity, GetCredentialRequest(listOf(GetPublicKeyCredentialOption(optionsJson)))).credential
                    (credential as? PublicKeyCredential)?.let { NativeResult.Ok(it.authenticationResponseJson) }
                        ?: NativeResult.Unavailable("unexpected credential")
                } catch (e: GetCredentialCancellationException) {
                    NativeResult.Cancelled
                } catch (e: GetCredentialException) {
                    Logger.w { "passkey sign-in unavailable: ${e.type}" }
                    NativeResult.Unavailable(e.type)
                }
            }
        }
    }
}
