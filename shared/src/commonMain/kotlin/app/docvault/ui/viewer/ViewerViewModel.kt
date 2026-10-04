package app.docvault.ui.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryStore
import app.docvault.data.viewer.DocumentCache
import app.docvault.data.viewer.FindInDocument
import app.docvault.data.viewer.FindMatch
import app.docvault.data.viewer.Layout
import app.docvault.data.viewer.OpenResult
import app.docvault.platform.PdfDocumentRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the viewer was opened from, for the origin bar ("Search result · page 7 · Back to results"). */
data class ViewerTarget(
    val documentId: String,
    val page: Int = 1,
    /** Page-text range to highlight; null for none. */
    val range: IntRange? = null,
    val origin: Origin = Origin.Library,
    val heading: String? = null,
) {
    enum class Origin { Library, Search }
}

sealed interface ViewerState {
    data class Loading(val doc: DocumentDto?, val bytes: Long = 0, val total: Long? = null) : ViewerState
    data class Ready(val doc: DocumentDto, val renderer: PdfDocumentRenderer, val layout: Layout?, val pageCount: Int) : ViewerState
    data class NotOnPhone(val doc: DocumentDto) : ViewerState
    data class Unsupported(val doc: DocumentDto) : ViewerState
    data class Failed(val doc: DocumentDto?, val code: String) : ViewerState
}

data class FindState(val open: Boolean = false, val query: String = "", val matches: List<FindMatch> = emptyList(), val index: Int = 0) {
    val current: FindMatch? get() = matches.getOrNull(index)
}

class ViewerViewModel(
    val target: ViewerTarget,
    private val library: LibraryStore,
    private val cache: DocumentCache,
) : ViewModel() {
    private val _state = MutableStateFlow<ViewerState>(ViewerState.Loading(null))
    val state: StateFlow<ViewerState> = _state.asStateFlow()
    private val _find = MutableStateFlow(FindState())
    val find: StateFlow<FindState> = _find.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    fun retry() = viewModelScope.launch { load() }

    private suspend fun load() {
        val doc = library.document(target.documentId)
        if (doc == null) {
            _state.value = ViewerState.Failed(null, "DOCUMENT_NOT_FOUND")
            return
        }
        _state.value = ViewerState.Loading(doc)
        _state.value = when (val r = cache.open(doc) { done, total -> _state.update { s -> if (s is ViewerState.Loading) s.copy(bytes = done, total = total) else s } }) {
            is OpenResult.Ready -> {
                val renderer = PdfDocumentRenderer(r.viewPath)
                ViewerState.Ready(doc, renderer, r.layout, renderer.pageCount.takeIf { it > 0 } ?: r.layout?.pages?.size ?: 0)
            }
            OpenResult.NotOnPhone -> ViewerState.NotOnPhone(doc)
            is OpenResult.Unsupported -> ViewerState.Unsupported(doc)
            is OpenResult.Failed -> ViewerState.Failed(doc, r.code)
        }
    }

    fun openFind() = _find.update { it.copy(open = true) }
    fun closeFind() = _find.update { FindState() }

    fun findQuery(q: String) {
        val layout = (state.value as? ViewerState.Ready)?.layout
        val matches = if (layout != null && q.isNotBlank()) FindInDocument.find(layout, q) else emptyList()
        _find.value = FindState(open = true, query = q, matches = matches, index = 0)
    }

    fun nextMatch() = _find.update { f -> if (f.matches.isEmpty()) f else f.copy(index = (f.index + 1) % f.matches.size) }
    fun previousMatch() = _find.update { f -> if (f.matches.isEmpty()) f else f.copy(index = (f.index - 1 + f.matches.size) % f.matches.size) }

    override fun onCleared() {
        (state.value as? ViewerState.Ready)?.renderer?.close()
    }
}
