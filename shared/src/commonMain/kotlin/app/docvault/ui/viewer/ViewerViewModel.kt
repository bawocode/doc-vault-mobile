package app.docvault.ui.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryController
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.UpdateDocumentRequest
import app.docvault.data.search.SearchStore
import app.docvault.data.highlights.HighlightColor
import app.docvault.data.highlights.HighlightDto
import app.docvault.data.highlights.HighlightRepository
import app.docvault.data.viewer.PageSelection
import app.docvault.data.viewer.TextSelection
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    enum class Origin { Library, Search, Ask }
}

sealed interface ViewerState {
    data class Loading(val doc: DocumentDto?, val bytes: Long = 0, val total: Long? = null) : ViewerState
    data class Ready(val doc: DocumentDto, val renderer: PdfDocumentRenderer, val layout: Layout?, val pageCount: Int, val startPage: Int = 1) : ViewerState
    data class NotOnPhone(val doc: DocumentDto) : ViewerState
    data class Unsupported(val doc: DocumentDto) : ViewerState
    data class Failed(val doc: DocumentDto?, val code: String) : ViewerState
    /** A Word file added on this phone: it can be shown once the server has converted it. */
    data class NotUploadedYet(val doc: DocumentDto) : ViewerState
}

data class FindState(val open: Boolean = false, val query: String = "", val matches: List<FindMatch> = emptyList(), val index: Int = 0) {
    val current: FindMatch? get() = matches.getOrNull(index)
}

class ViewerViewModel(
    val target: ViewerTarget,
    private val library: LibraryStore,
    private val cache: DocumentCache,
    private val controller: LibraryController,
    private val prompts: SearchStore,
    private val highlightRepo: HighlightRepository,
    private val device: app.docvault.data.device.DeviceStore,
) : ViewModel() {
    /** Continue reading: remembers the page you're on (this phone only). */
    fun pageSeen(page: Int) = viewModelScope.launch {
        if (page != lastSaved) {
            lastSaved = page
            device.putReadingPosition(target.documentId, page, kotlin.time.Clock.System.now().toEpochMilliseconds())
        }
    }
    private var lastSaved = -1
    /** Your highlights and notes in this document, in reading order (offline-first). */
    val highlights: StateFlow<List<HighlightDto>> = highlightRepo.forDocument(target.documentId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The text being selected for a new highlight; null when nothing is selected. */
    private val _selection = MutableStateFlow<PageSelection?>(null)
    val selection: StateFlow<PageSelection?> = _selection.asStateFlow()
    fun select(sel: PageSelection?) { _selection.value = sel }

    /** The last colour used is the default for the next highlight. */
    private val _lastColor = MutableStateFlow(HighlightColor.Yellow)
    val lastColor: StateFlow<HighlightColor> = _lastColor.asStateFlow()

    fun highlightSelection(color: HighlightColor, note: String? = null) {
        val sel = _selection.value ?: return
        val page = (state.value as? ViewerState.Ready)?.layout?.page(sel.page) ?: return
        val text = TextSelection.text(page, sel).take(2000)
        if (text.isEmpty()) return
        _lastColor.value = color
        _selection.value = null
        viewModelScope.launch { highlightRepo.create(target.documentId, sel.page, sel.start, sel.end, text, color, note) }
    }

    fun selectedText(): String? {
        val sel = _selection.value ?: return null
        val page = (state.value as? ViewerState.Ready)?.layout?.page(sel.page) ?: return null
        return TextSelection.text(page, sel)
    }

    fun recolor(h: HighlightDto, color: HighlightColor) {
        _lastColor.value = color
        viewModelScope.launch { highlightRepo.save(h.copy(color = color.key)) }
    }
    fun setNote(h: HighlightDto, note: String?) = viewModelScope.launch { highlightRepo.save(h.copy(note = note?.trim()?.ifEmpty { null })) }
    fun deleteHighlight(h: HighlightDto) = viewModelScope.launch { highlightRepo.delete(h) }

    fun toggleFavourite() = viewModelScope.launch {
        val d = doc.value ?: return@launch
        controller.setFavourite(d.id, d.favouritedAt == null)
    }

    /** Page zoom (bigger text): 1× fits the width; pinch or A−/A+ (2026-10-07). */
    private val _zoom = MutableStateFlow(1f)
    val zoom: StateFlow<Float> = _zoom.asStateFlow()
    fun zoomBy(factor: Float) = _zoom.update { (it * factor).coerceIn(MIN_ZOOM, MAX_ZOOM) }
    fun zoomStep(up: Boolean) = _zoom.update { z ->
        if (up) ZOOM_STEPS.firstOrNull { it > z + 0.01f } ?: MAX_ZOOM else ZOOM_STEPS.lastOrNull { it < z - 0.01f } ?: MIN_ZOOM
    }

    companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 3f
        val ZOOM_STEPS = listOf(1f, 1.25f, 1.5f, 2f, 2.5f, 3f)
    }
    /** The live card (edits, tags, suggestion) while the viewer is open. */
    val doc: StateFlow<DocumentDto?> = library.feed().map { docs -> docs.firstOrNull { it.id == target.documentId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val categories = library.categories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The categorise sheet opens by itself on the first open of a document with a pending suggestion, once (CAT-7). */
    private val _autoCategorise = MutableStateFlow(false)
    val autoCategorise: StateFlow<Boolean> = _autoCategorise.asStateFlow()
    fun categoriseShown() { _autoCategorise.value = false }

    fun edit(request: UpdateDocumentRequest) = viewModelScope.launch { controller.edit(target.documentId, request) }
    fun addTag(name: String) = viewModelScope.launch { controller.addTag(target.documentId, name) }
    fun removeTag(tagId: String) = viewModelScope.launch { controller.removeTag(target.documentId, tagId) }
    fun resolveSuggestion(action: String, categoryIds: List<String>? = null, keepTagIds: List<String>? = null) =
        viewModelScope.launch { controller.resolveSuggestion(target.documentId, action, categoryIds, keepTagIds) }

    private val _state = MutableStateFlow<ViewerState>(ViewerState.Loading(null))
    val state: StateFlow<ViewerState> = _state.asStateFlow()
    private val _find = MutableStateFlow(FindState())
    val find: StateFlow<FindState> = _find.asStateFlow()

    init {
        viewModelScope.launch { load() }
        viewModelScope.launch { highlightRepo.refresh(target.documentId) }
    }

    fun retry() = viewModelScope.launch { load() }

    private suspend fun load() {
        val doc = library.document(target.documentId)
        if (doc == null) {
            // Added on this phone but not uploaded yet (offline, or waiting for Wi-Fi): open the staged copy.
            val pending = library.upload(target.documentId)
            _state.value = when {
                pending == null -> ViewerState.Failed(null, "DOCUMENT_NOT_FOUND")
                pending.fileType == "pdf" -> {
                    val renderer = PdfDocumentRenderer(pending.stagedPath)
                    ViewerState.Ready(pending.asLocalDocument(), renderer, null, renderer.pageCount.coerceAtLeast(1), 1)
                }
                else -> ViewerState.NotUploadedYet(pending.asLocalDocument())
            }
            return
        }
        _state.value = ViewerState.Loading(doc)
        _state.value = when (val r = cache.open(doc) { done, total -> _state.update { s -> if (s is ViewerState.Loading) s.copy(bytes = done, total = total) else s } }) {
            is OpenResult.Ready -> {
                if (doc.suggestion?.state == "pending" && !prompts.wasSuggestionPrompted(doc.id)) {
                    prompts.markSuggestionPrompted(doc.id, kotlin.time.Clock.System.now().toEpochMilliseconds())
                    _autoCategorise.value = true
                }
                val renderer = PdfDocumentRenderer(r.viewPath)
                val pages = renderer.pageCount.takeIf { it > 0 } ?: r.layout?.pages?.size ?: 0
                // Opened plainly (not at a search hit or citation): pick up where you stopped.
                val plain = target.range == null && target.origin == ViewerTarget.Origin.Library && target.page == 1
                val start = (if (plain) device.readingPosition(doc.id) ?: 1 else target.page).coerceIn(1, pages.coerceAtLeast(1))
                ViewerState.Ready(doc, renderer, r.layout, pages, start)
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

/** A document added on this phone that the server hasn't received yet, as the viewer shows it. */
fun app.docvault.data.documents.PendingUpload.asLocalDocument(): DocumentDto = DocumentDto(
    id = documentId, title = title, titleSource = "filename", originalFilename = filename, fileType = fileType,
    mimeType = mimeType, sizeBytes = sizeBytes, sha256 = sha256, pageCount = pageCount, status = "uploading", stage = "upload",
    summaryStatus = "pending", indexStatus = "pending", createdAt = "", updatedAt = "",
)
