package app.docvault.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.DocumentDetailDto
import app.docvault.data.documents.LibraryController
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.SyncEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryState(
    val loaded: Boolean = false,
    val cards: List<CardModel> = emptyList(),
    val offline: Boolean = false,
    val selecting: Boolean = false,
    val selected: Set<String> = emptySet(),
)

class LibraryViewModel(private val controller: LibraryController, private val store: LibraryStore) : ViewModel() {
    private val selection = MutableStateFlow<Set<String>?>(null) // null = not in Select mode

    private val cards = combine(
        store.feed(), store.uploads(), controller.uploads.progress, controller.progress.progress, store.categories(),
    ) { docs, uploads, sent, live, categories -> buildCards(docs, uploads, sent, live, categories) }

    val state: StateFlow<LibraryState> = combine(cards, selection, controller.sync.status) { cards, sel, sync ->
        val ids = cards.mapTo(HashSet()) { it.id }
        LibraryState(
            loaded = true,
            cards = cards,
            offline = (sync as? SyncEngine.Status.Failed)?.offline == true,
            selecting = sel != null,
            selected = sel.orEmpty().filterTo(HashSet()) { it in ids },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    val messages = controller.messages

    fun refresh() = controller.sync.request()

    fun startSelecting() = selection.update { emptySet() }
    fun stopSelecting() = selection.update { null }
    fun toggle(id: String) = selection.update { sel -> sel?.let { if (id in it) it - id else it + id } }

    fun delete(ids: Collection<String>) {
        stopSelecting()
        ids.forEach { id -> viewModelScope.launch { controller.delete(id) } }
    }

    fun retry(id: String) = viewModelScope.launch { controller.retry(id) }
    fun keepFileOnly(id: String) = viewModelScope.launch { controller.keepFileOnly(id) }
    fun pause(id: String) = viewModelScope.launch { controller.uploads.pause(id) }
    fun resume(id: String) = viewModelScope.launch { controller.uploads.resume(id) }

    suspend fun detail(id: String): DocumentDetailDto? = controller.detail(id)

    val categories = store.categories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    suspend fun document(id: String) = store.document(id)

    fun resolveSuggestion(id: String, action: String, categoryIds: List<String>? = null, keepTagIds: List<String>? = null) =
        viewModelScope.launch { controller.resolveSuggestion(id, action, categoryIds, keepTagIds) }

    fun setCategories(id: String, categoryIds: List<String>) = viewModelScope.launch { controller.setCategories(id, categoryIds) }

    fun addToCategories(ids: Collection<String>, categoryIds: List<String>) {
        stopSelecting()
        viewModelScope.launch { controller.addToCategories(ids, categoryIds) }
    }
}
