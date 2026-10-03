package app.docvault.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.auth.AuthRepository
import app.docvault.data.remote.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Code step (design proposal — the design assumed passwords, ADR-0006). Six digits auto-submit;
 * success flips AuthRepository to signed-in, which swaps the whole UI to the app.
 */
class CodeViewModel(private val auth: AuthRepository) : ViewModel() {
    data class State(
        val email: String = "",
        val code: String = "",
        val codeError: String? = null,
        val verifying: Boolean = false,
        val banner: BannerText? = null,
        val bannerIsError: Boolean = true,
        /** Seconds until "Send a new code" is enabled again. */
        val resendIn: Int = 0,
        val resending: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var cooldown: Job? = null

    fun start(email: String) {
        if (_state.value.email == email) return
        _state.value = State(email = email)
        startCooldown()
    }

    fun onCodeChange(value: String) {
        val digits = value.filter(Char::isDigit).take(6)
        _state.update { it.copy(code = digits, codeError = null) }
        if (digits.length == 6 && !_state.value.verifying) onContinue()
    }

    fun onContinue() {
        val s = _state.value
        if (s.code.length != 6) {
            _state.update { it.copy(codeError = AuthCopy.CODE_INCOMPLETE) }
            return
        }
        _state.update { it.copy(verifying = true, banner = null) }
        viewModelScope.launch {
            try {
                auth.verifyCode(s.email, s.code) // on success the app switches away from auth
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val expired = e is ApiException.Http && e.code == "CODE_EXPIRED"
                _state.update {
                    it.copy(verifying = false, banner = AuthCopy.banner(e), bannerIsError = true, code = if (expired) "" else it.code)
                }
                return@launch
            }
            _state.update { it.copy(verifying = false) }
        }
    }

    fun onResend() {
        val s = _state.value
        if (s.resendIn > 0 || s.resending) return
        _state.update { it.copy(resending = true, banner = null, code = "") }
        viewModelScope.launch {
            try {
                auth.requestCode(s.email)
                _state.update { it.copy(banner = BannerText("New code sent.", "Check your email for the latest code."), bannerIsError = false) }
                startCooldown()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(banner = AuthCopy.banner(e), bannerIsError = true) }
            } finally {
                _state.update { it.copy(resending = false) }
            }
        }
    }

    private fun startCooldown() {
        cooldown?.cancel()
        cooldown = viewModelScope.launch {
            for (left in RESEND_COOLDOWN_S downTo 0) {
                _state.update { it.copy(resendIn = left) }
                if (left > 0) delay(1_000)
            }
        }
    }

    companion object {
        const val RESEND_COOLDOWN_S = 30
    }
}
