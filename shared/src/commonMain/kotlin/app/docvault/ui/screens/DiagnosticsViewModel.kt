package app.docvault.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.remote.HealthApi
import app.docvault.data.remote.ServerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Debug-only "server connection" check: proves the app reaches the local API (Stage 0). */
class DiagnosticsViewModel(private val health: HealthApi) : ViewModel() {
    sealed interface State {
        data object Checking : State
        data class Done(val status: ServerStatus) : State
    }

    private val _state = MutableStateFlow<State>(State.Checking)
    val state: StateFlow<State> = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        _state.value = State.Checking
        viewModelScope.launch { _state.value = State.Done(health.ready()) }
    }
}
