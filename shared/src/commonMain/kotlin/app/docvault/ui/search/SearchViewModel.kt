package app.docvault.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.DocumentsApi
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.SearchFilters
import app.docvault.data.documents.SearchHitDto
import app.docvault.data.intelligence.FactSearchResponseDto
import app.docvault.data.intelligence.IntelligenceApi
import app.docvault.platform.todayLocal
import app.docvault.data.remote.ApiException
import app.docvault.data.search.HitSource
import app.docvault.data.search.LocalSearch
import app.docvault.data.search.Passage
import app.docvault.data.search.SearchList
import app.docvault.data.search.SearchMerge
import app.docvault.data.search.SearchRow
import app.docvault.data.search.SearchStore
import app.docvault.data.search.Snippet
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

data class SearchState(
    val query: String = "",
    val filters: SearchFilters = SearchFilters(),
    val list: SearchList = SearchList(),
    val docs: Map<String, DocumentDto> = emptyMap(),
    /** True until the server keyword results for the current query arrive (or fail). */
    val serverPending: Boolean = false,
    /** True while "Related by meaning" results are being fetched ("Finding related…"). */
    val relatedPending: Boolean = false,
    /** The meaning-based search is temporarily unavailable (embedding service down); keyword results stand. */
    val relatedUnavailable: Boolean = false,
    val offline: Boolean = false,
    val recent: List<String> = emptyList(),
    /** Documents whose page text is on this phone (offline note, SCR-p17). */
    val cachedCount: Long = 0,
    /** "Find anything": answers and matches from the documents' extracted details (P2). */
    val facts: FactSearchResponseDto? = null,
    /** The model is reading the query (after Search on the keyboard, when the rules weren't sure). */
    val readingQuestion: Boolean = false,
) {
    val hasQuery: Boolean get() = query.isNotBlank()
    val keywordCount: Int get() = list.keyword.size
    val settled: Boolean get() = hasQuery && !serverPending && !relatedPending
}

/**
 * Search Mode A (ADR-0002): local FTS5 results render on every keystroke; the server keyword search
 * runs on every keystroke too (the previous call is cancelled) and its results append without moving
 * visible rows (SRCH-2). After a 250 ms pause in typing, documents related by meaning append below a
 * divider, excluding every document already shown. Offline, only local results show, with a calm
 * banner (OFF-1/3).
 */
class SearchViewModel(
    private val local: LocalSearch,
    private val api: DocumentsApi,
    private val library: LibraryStore,
    private val searchStore: SearchStore,
    /** Null where facts search isn't wired (tests of keyword search). */
    private val intelligence: IntelligenceApi? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()
    val categories: StateFlow<List<CategoryDto>> = library.categories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private var job: Job? = null
    private var deepJob: Job? = null

    init {
        viewModelScope.launch {
            _state.update { it.copy(recent = searchStore.recentSearches(), cachedCount = searchStore.cachedDocumentCount()) }
        }
    }

    fun onQuery(q: String) {
        _state.update { it.copy(query = q) }
        run()
    }

    fun onFilters(f: SearchFilters) {
        _state.update { it.copy(filters = f) }
        run()
    }

    /** Called when the user opens a result or submits: remembered for "Recent searches". */
    fun remember() {
        val q = state.value.query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            searchStore.addRecentSearch(q, Clock.System.now().toEpochMilliseconds())
            _state.update { it.copy(recent = searchStore.recentSearches()) }
        }
    }

    /**
     * Search on the keyboard: when the rules couldn't read a question ("anything about my cover for the
     * car?"), the model reads it (seconds on the local model) and the details refine.
     */
    fun submit() {
        remember()
        val q = state.value.query.trim()
        val current = state.value.facts
        val api = intelligence ?: return
        if (q.split(' ').size < 2 || current == null || current.plan.confident || state.value.offline) return
        deepJob?.cancel()
        deepJob = viewModelScope.launch {
            _state.update { it.copy(readingQuestion = true) }
            try {
                val deep = api.searchFacts(q, todayLocal().iso(), deep = true)
                _state.update { if (it.query.trim() == q) it.copy(facts = deep) else it }
            } catch (e: ApiException) {
                // The keyword and meaning results stand.
            } finally {
                _state.update { it.copy(readingQuestion = false) }
            }
        }
    }

    private fun run() {
        job?.cancel()
        deepJob?.cancel()
        val q = state.value.query
        val filters = state.value.filters
        if (q.isBlank()) {
            _state.update { it.copy(list = SearchList(), serverPending = false, relatedPending = false, facts = null, readingQuestion = false) }
            return
        }
        job = viewModelScope.launch {
            intelligence?.let { api ->
                // Facts arrive alongside keyword results; filters (category, type) don't apply to them.
                launch {
                    val res = runCatching { api.searchFacts(q.trim(), todayLocal().iso()) }.getOrNull()
                    _state.update { it.copy(facts = res?.takeIf { r -> r.items.isNotEmpty() || r.plan.intent == "answer" }) }
                }
            }
            val typed = TimeSource.Monotonic.markNow()
            val localResults = local.search(q, filters)
            _state.update { s ->
                s.copy(
                    list = SearchList(keyword = localResults.map { it.row }),
                    docs = s.docs + localResults.associate { it.doc.id to it.doc },
                    serverPending = true,
                    relatedPending = true, // until the related tail settles, so "No results" never flashes during the pause
                    relatedUnavailable = false,
                )
            }
            try {
                val server = api.searchLexical(q.trim(), filters).items
                val known = server.mapNotNull { hit -> library.document(hit.documentId)?.let { hit to it } }
                _state.update { s ->
                    s.copy(
                        list = SearchMerge.mergeServerKeyword(s.list, known.map { (hit, _) -> hit.toRow() }),
                        docs = s.docs + known.associate { (_, d) -> d.id to d },
                        serverPending = false,
                        offline = false,
                    )
                }
            } catch (e: ApiException.Network) {
                _state.update { it.copy(serverPending = false, relatedPending = false, offline = true, cachedCount = searchStore.cachedDocumentCount()) }
                return@launch // offline: no meaning-based tail (the banner says it will come back)
            } catch (e: ApiException.Http) {
                _state.update { it.copy(serverPending = false) }
            }
            // A keystroke cancels this job, so this is the 250 ms pause; it runs after keyword rows are placed
            // so their documents can be excluded.
            delay(RELATED_PAUSE - typed.elapsedNow())
            related(q.trim(), filters)
        }
    }

    private suspend fun related(q: String, filters: SearchFilters) {
        try {
            val res = api.searchSemantic(q, filters, exclude = state.value.list.ids)
            val known = res.items.mapNotNull { hit -> library.document(hit.documentId)?.let { hit to it } }
            _state.update { s ->
                s.copy(
                    list = SearchMerge.mergeRelated(s.list, known.map { (hit, _) -> hit.toRow() }),
                    docs = s.docs + known.associate { (_, d) -> d.id to d },
                    relatedPending = false,
                    relatedUnavailable = res.degraded,
                )
            }
        } catch (e: ApiException) {
            // Keyword search reached the server moments ago, so a failure here (often a slow embedding
            // service timing out) isn't "offline": keyword results stand and the related tail says so.
            _state.update { it.copy(relatedPending = false, relatedUnavailable = true) }
        }
    }

    /** Library size for the offline note ("Searching the 38 documents saved on this phone"). */
    suspend fun libraryCount(): Int = library.feed().first().size

    companion object {
        val RELATED_PAUSE = 250.milliseconds
    }
}

internal fun SearchHitDto.toRow(): SearchRow = SearchRow(
    documentId = documentId,
    source = if (relatedLabel != null) HitSource.Related else HitSource.Server,
    passage = match?.let { m ->
        Passage(
            page = m.page,
            headingPath = m.headingPath,
            snippet = Snippet(m.snippet, m.highlights.mapNotNull { r -> if (r.size == 2 && r[1] > r[0]) r[0] until r[1] else null }),
            charRange = if (m.charRange.size == 2 && m.charRange[1] > m.charRange[0]) m.charRange[0] until m.charRange[1] else null,
        )
    },
    relatedLabel = relatedLabel,
)
