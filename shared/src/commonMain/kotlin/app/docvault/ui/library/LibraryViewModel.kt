package app.docvault.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.DocumentDetailDto
import app.docvault.data.documents.LibraryController
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.SyncEngine
import app.docvault.data.documents.UploadState
import app.docvault.data.documents.UploadWait
import app.docvault.data.search.SearchStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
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
    /** Uploads not yet sent (queued or in progress), and why they're held back, if they are. */
    val waitingUploads: Int = 0,
    val waitingFor: UploadWait? = null,
    /** Shown for a few seconds after reconnecting with uploads waiting: sending of total. */
    val backOnline: Pair<Int, Int>? = null,
    val view: LibraryView = LibraryView(),
    /** "Continue reading": recently opened documents and the page you were on. */
    val recent: List<RecentItem> = emptyList(),
)

data class RecentItem(val id: String, val title: String, val fileType: String, val page: Int?)

class LibraryViewModel(
    private val controller: LibraryController,
    private val store: LibraryStore,
    private val search: SearchStore,
    private val highlights: app.docvault.data.highlights.HighlightRepository,
    private val settings: app.docvault.data.offline.OfflineStore,
    private val device: app.docvault.data.device.DeviceStore,
) : ViewModel() {
    val view: StateFlow<LibraryView> = settings.settingFlow(VIEW_KEY).map { LibraryView.decode(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryView())

    fun setView(v: LibraryView) = viewModelScope.launch { settings.putSetting(VIEW_KEY, v.encode()) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val recent = store.feed().mapLatest { docs ->
        LibraryView.recentlyOpened(docs).map { RecentItem(it.id, it.title, it.fileType, device.readingPosition(it.id)) }
    }
    private val selection = MutableStateFlow<Set<String>?>(null) // null = not in Select mode
    private val backOnline = MutableStateFlow<Pair<Int, Int>?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val cached = store.feed().mapLatest { search.cachedFiles().mapTo(HashSet()) { it.documentId } }

    private val arranged = combine(store.feed(), view, highlights.documentsWithHighlights()) { docs, v, notes -> v.apply(docs, notes) }

    private val cards = combine(
        combine(arranged, store.uploads(), controller.uploads.progress) { d, u, p -> Triple(d, u, p) },
        controller.progress.progress, store.categories(), cached,
    ) { (docs, uploads, sent), live, categories, cachedIds -> buildCards(docs, uploads, sent, live, categories, cachedIds) }

    init {
        // "Back online. Uploads resumed · 2 of 2 sending." for a few seconds after reconnecting.
        viewModelScope.launch {
            // Counted while offline, not at the moment of reconnecting: small files can finish uploading
            // before the count would be taken.
            var wasOnline = controller.network.status.value.online
            var waitingOffline = 0 to 0
            combine(controller.network.status, store.uploads()) { n, ups -> n to ups }.collect { (n, ups) ->
                if (!n.online) {
                    waitingOffline = ups.count { it.state == UploadState.Queued || it.state == UploadState.Uploading } to ups.size
                } else if (!wasOnline && waitingOffline.first > 0) {
                    backOnline.value = waitingOffline
                    waitingOffline = 0 to 0
                    launch {
                        delay(6_000)
                        backOnline.value = null
                    }
                }
                wasOnline = n.online
            }
        }
    }

    val state: StateFlow<LibraryState> = combine(
        cards, selection, controller.sync.status, controller.network.status,
        combine(store.uploads(), controller.uploads.progress, backOnline, view, recent) { u, p, b, v, r -> Extra(u, p, b, v, r) },
    ) { cards, sel, sync, network, (uploads, progress, back, v, r) ->
        val ids = cards.mapTo(HashSet()) { it.id }
        val waiting = uploads.filter { it.state == UploadState.Queued || it.state == UploadState.Uploading }
        LibraryState(
            loaded = true,
            cards = cards,
            offline = !network.online || (sync as? SyncEngine.Status.Failed)?.offline == true,
            selecting = sel != null,
            selected = sel.orEmpty().filterTo(HashSet()) { it in ids },
            waitingUploads = waiting.size,
            waitingFor = when {
                waiting.isEmpty() -> null
                !network.online -> UploadWait.Network
                waiting.any { progress[it.documentId]?.waitingForWifi == true } -> UploadWait.WiFi
                else -> null
            },
            backOnline = back,
            view = v,
            recent = r,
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
    fun setFavourite(id: String, favourite: Boolean) = viewModelScope.launch { controller.setFavourite(id, favourite) }

    fun addToCategories(ids: Collection<String>, categoryIds: List<String>) {
        stopSelecting()
        viewModelScope.launch { controller.addToCategories(ids, categoryIds) }
    }

    private data class Extra(
        val uploads: List<app.docvault.data.documents.PendingUpload>,
        val progress: Map<String, app.docvault.data.documents.UploadProgress>,
        val back: Pair<Int, Int>?,
        val view: LibraryView,
        val recent: List<RecentItem>,
    )

    private companion object {
        const val VIEW_KEY = "library.view"
    }
}
