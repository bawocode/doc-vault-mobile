package app.docvault.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.auth.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Email step (SCR-p7): validate on blur, request a code, then move to the code step. */
class SignInViewModel(private val auth: AuthRepository) : ViewModel() {
    data class State(
        val email: String = "",
        val emailError: String? = null,
        val sending: Boolean = false,
        /** Over 10 s: the button offers a retry with "Taking longer than usual" (SCR-p8 annotation). */
        val slow: Boolean = false,
        val banner: BannerText? = null,
    )

    sealed interface Effect {
        data class CodeSent(val email: String) : Effect
        data object FocusEmail : Effect
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _effects = Channel<Effect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()
    private var request: Job? = null

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, emailError = if (it.emailError != null && isPlausibleEmail(value)) null else it.emailError) }

    fun onEmailBlur() = _state.update { s -> s.copy(emailError = if (s.email.isNotBlank() && !isPlausibleEmail(s.email)) AuthCopy.EMAIL_INVALID else null) }

    fun onContinue() {
        val email = _state.value.email.trim()
        if (!isPlausibleEmail(email)) {
            _state.update { it.copy(emailError = AuthCopy.EMAIL_INVALID) }
            _effects.trySend(Effect.FocusEmail)
            return
        }
        request?.cancel() // a retry after "taking longer than usual" replaces the slow request
        _state.update { it.copy(sending = true, slow = false, banner = null, emailError = null) }
        request = viewModelScope.launch {
            val slowTimer = launch {
                delay(SLOW_AFTER_MS)
                _state.update { it.copy(slow = true) }
            }
            try {
                auth.requestCode(email)
                _effects.send(Effect.CodeSent(email))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(banner = AuthCopy.banner(e)) }
            } finally {
                slowTimer.cancel()
                _state.update { it.copy(sending = false, slow = false) }
            }
        }
    }

    companion object {
        const val SLOW_AFTER_MS = 10_000L
    }
}
