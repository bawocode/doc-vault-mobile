package app.docvault.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.auth.AuthApi
import app.docvault.data.auth.AuthRepository
import app.docvault.data.auth.PasskeyDto
import app.docvault.data.remote.ApiException
import app.docvault.data.remote.ApiJson
import app.docvault.platform.NativeResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64
import kotlin.random.Random

data class OnboardingState(val methods: List<String> = listOf("email"), val busy: String? = null, val error: String? = null)

/** Onboarding sign-in buttons (SCR-p6): the server says which methods are on; the phone does the rest. */
class OnboardingViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingState())
    val state: StateFlow<OnboardingState> = _state.asStateFlow()

    init {
        viewModelScope.launch { _state.update { it.copy(methods = auth.providers()) } }
    }

    fun google(getToken: suspend (nonce: String) -> NativeResult) = run("google") {
        val nonce = Base64.UrlSafe.encode(Random.nextBytes(32)).trimEnd('=')
        when (val r = getToken(nonce)) {
            is NativeResult.Ok -> auth.signInWithGoogle(r.value, nonce)
            is NativeResult.Unavailable -> _state.update { it.copy(error = NativeCopy.GOOGLE_UNAVAILABLE) }
            NativeResult.Cancelled -> Unit
        }
    }

    fun passkey(get: suspend (optionsJson: String) -> NativeResult) = run("passkey") {
        val challenge = auth.passkeyChallenge()
        when (val r = get(challenge.options.toString())) {
            is NativeResult.Ok -> auth.signInWithPasskey(challenge.challengeId, ApiJson.parseToJsonElement(r.value).jsonObject)
            is NativeResult.Unavailable -> _state.update { it.copy(error = NativeCopy.NO_PASSKEY) }
            NativeResult.Cancelled -> Unit
        }
    }

    private fun run(which: String, block: suspend () -> Unit) {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = which, error = null) }
            try {
                block()
            } catch (e: ApiException) {
                _state.update { it.copy(error = NativeCopy.error(e)) }
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }
}

data class SignInMethodsState(
    val methods: List<String> = emptyList(),
    val passkeys: List<PasskeyDto>? = null,
    val serverPasskeys: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
)

/** Profile › Sign-in methods: what you can sign in with, and your passkeys (add, remove). */
class SignInMethodsViewModel(private val api: AuthApi, private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(SignInMethodsState())
    val state: StateFlow<SignInMethodsState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                val server = auth.providers()
                val me = api.me()
                _state.update {
                    it.copy(
                        methods = me.signInMethods,
                        serverPasskeys = "passkey" in server,
                        passkeys = if ("passkey" in server) api.passkeys() else emptyList(),
                        error = null,
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(error = NativeCopy.error(e)) }
            }
        }
    }

    fun addPasskey(create: suspend (optionsJson: String) -> NativeResult, label: String) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                when (val r = create(api.passkeyRegisterOptions().toString())) {
                    is NativeResult.Ok -> {
                        api.passkeyRegister(ApiJson.parseToJsonElement(r.value).jsonObject, label)
                        refresh()
                    }
                    is NativeResult.Unavailable -> _state.update { it.copy(error = NativeCopy.CANT_CREATE) }
                    NativeResult.Cancelled -> Unit
                }
            } catch (e: ApiException) {
                _state.update { it.copy(error = NativeCopy.error(e)) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun remove(id: String) {
        viewModelScope.launch {
            try {
                api.removePasskey(id)
                refresh()
            } catch (e: ApiException) {
                _state.update { it.copy(error = NativeCopy.error(e)) }
            }
        }
    }
}

object NativeCopy {
    const val GOOGLE_UNAVAILABLE = "No Google account is available on this phone. Add one in Settings, or continue with email."
    const val NO_PASSKEY = "No DocVault passkey on this phone yet. Sign in with email, then add one in Profile › Sign-in methods."
    const val CANT_CREATE = "This phone couldn't create a passkey. Check that a screen lock is set up, then try again."

    fun error(e: ApiException): String = when (e) {
        is ApiException.Network -> "No connection. Try again when you're back online."
        is ApiException.Http -> when (e.code) {
            "ID_TOKEN_INVALID" -> "We couldn't confirm that Google sign-in. Try again."
            "PASSKEY_INVALID" -> "That passkey didn't work. Try again or use an email code."
            "PASSKEY_EXISTS" -> "This passkey is already saved."
            "EMAIL_REQUIRED" -> "We need your email address to create an account. Try again and share your email."
            "ACCOUNT_DELETING" -> "This account is being deleted. You can create a new one in a few minutes."
            "PROVIDER_DISABLED" -> "This sign-in method isn't available yet."
            "RATE_LIMITED" -> "Too many tries. Wait a few minutes, then try again."
            else -> "Something went wrong. Try again."
        }
    }

    fun method(m: String) = when (m) {
        "email" -> "Email code"
        "google" -> "Google"
        "apple" -> "Apple"
        "passkey" -> "Passkey"
        else -> m
    }
}

