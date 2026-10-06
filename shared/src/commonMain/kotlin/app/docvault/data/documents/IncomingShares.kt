package app.docvault.data.documents

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Files shared into DocVault from other apps (Android share target, iOS Share Extension), already
 * copied into app storage. They wait here until the library is on screen (after sign-in if needed),
 * which opens the Add-Picker with them so the user can choose a category and confirm.
 */
object IncomingShares {
    private val _pending = MutableStateFlow<List<PickedFile>>(emptyList())
    val pending: StateFlow<List<PickedFile>> = _pending.asStateFlow()

    fun offer(files: List<PickedFile>) {
        if (files.isNotEmpty()) _pending.update { it + files }
    }

    /** Hands everything waiting to the caller exactly once. */
    fun take(): List<PickedFile> {
        val files = _pending.value
        _pending.update { emptyList() }
        return files
    }
}
