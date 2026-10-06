package app.docvault.ui.ask

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.ask.AnswerState
import app.docvault.data.ask.AnswerStatus
import app.docvault.data.ask.AskApi
import app.docvault.data.ask.AskSuggestionDto
import app.docvault.data.ask.ConversationDto
import app.docvault.data.ask.FeedbackRequest
import app.docvault.data.ask.ScopeDto
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryStore
import app.docvault.data.remote.ApiException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.docvault.data.ask.ConversationDetailDto
import app.docvault.data.offline.OfflineStore
import app.docvault.data.offline.SavedAnswer
import app.docvault.data.remote.ApiJson
import app.docvault.platform.NetworkMonitor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
internal fun newClientMessageId(): String = Uuid.generateV7().toString()

/** What a conversation may draw on (Ask home segmented control). */
sealed interface AskScope {
    data object All : AskScope
    data class Category(val category: CategoryDto) : AskScope
    data class Document(val document: DocumentDto) : AskScope

    fun dto(): ScopeDto = when (this) {
        All -> ScopeDto.All
        is Category -> ScopeDto.category(category.id)
        is Document -> ScopeDto.document(document.id)
    }
}

data class AskHomeState(
    val scope: AskScope = AskScope.All,
    val suggestions: List<AskSuggestionDto> = emptyList(),
    val recent: List<ConversationDto> = emptyList(),
    /** Conversations saved on this phone, shown when offline ("Saved answers · available offline"). */
    val saved: List<SavedConversation> = emptyList(),
    val offline: Boolean = false,
    val starting: Boolean = false,
    val error: String? = null,
)

/** A saved conversation's row: title, scope and how many citations its answers carry. */
data class SavedConversation(val conversation: ConversationDto, val citations: Int)

/** Ask home (SCR-p28, p43 offline): scope, starter questions, recent or saved conversations. */
class AskHomeViewModel(
    private val api: AskApi,
    library: LibraryStore,
    private val saved: SavedAnswers,
    network: NetworkMonitor,
) : ViewModel() {
    private val _state = MutableStateFlow(AskHomeState())
    val state: StateFlow<AskHomeState> = _state.asStateFlow()
    val documents: StateFlow<List<DocumentDto>> =
        library.feed().map { docs -> docs.filter { it.status == "ready" } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories: StateFlow<List<CategoryDto>> = library.categories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Opened conversation: its id and the first question to ask in it. */
    data class Opened(val conversationId: String, val question: String?)
    private val _opened = MutableSharedFlow<Opened>(extraBufferCapacity = 1)
    val opened: SharedFlow<Opened> = _opened

    init {
        // Reconnecting refreshes; losing the connection switches to saved answers.
        viewModelScope.launch {
            network.status.map { it.online }.distinctUntilChanged().collect { online ->
                if (online) refresh() else _state.update { it.copy(offline = true, saved = saved.list()) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                val suggestions = api.suggestions().questions
                val recent = api.conversations().items
                _state.update { it.copy(suggestions = suggestions, recent = recent, offline = false) }
            } catch (e: ApiException.Network) {
                _state.update { it.copy(offline = true, saved = saved.list()) }
            } catch (e: ApiException.Http) {
                _state.update { it.copy(offline = false) }
            }
        }
    }

    fun setScope(scope: AskScope) = _state.update { it.copy(scope = scope) }

    fun ask(question: String) {
        val q = question.trim()
        if (q.isEmpty() || state.value.starting) return
        _state.update { it.copy(starting = true, error = null) }
        viewModelScope.launch {
            try {
                val conv = api.createConversation(state.value.scope.dto())
                _opened.tryEmit(Opened(conv.id, q))
                _state.update { it.copy(starting = false) }
            } catch (e: ApiException.Network) {
                _state.update { it.copy(starting = false, offline = true) }
            } catch (e: ApiException.Http) {
                _state.update { it.copy(starting = false, error = AskCopy.START_FAILED) }
            }
        }
    }

    fun open(conversation: ConversationDto) {
        _opened.tryEmit(Opened(conversation.id, null))
    }
}

/** One question and its answer. */
data class Turn(val clientMessageId: String, val question: String, val answer: AnswerState, val feedback: String? = null)

data class ConversationState(
    val loading: Boolean = true,
    val scope: ScopeDto = ScopeDto.All,
    val turns: List<Turn> = emptyList(),
    /** The connection dropped mid-answer: offer "Try again" / "Keep partial answer". */
    val connectionLost: Boolean = false,
    val offline: Boolean = false,
    val notFound: Boolean = false,
) {
    val answering: Boolean get() = turns.lastOrNull()?.answer?.status == AnswerStatus.Streaming
}

/**
 * One conversation (SCR-p29–31): saved turns, then answers streamed into the last turn. Leaving the
 * screen cancels the stream; the server keeps what was shown as a partial answer (ASK-8).
 */
class ConversationViewModel(
    private val conversationId: String,
    initialQuestion: String?,
    private val api: AskApi,
    private val saved: SavedAnswers? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ConversationState())
    val state: StateFlow<ConversationState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            try {
                val c = api.conversation(conversationId)
                saved?.save(c)
                _state.update { it.copy(loading = false, scope = c.scope, turns = turnsOf(c)) }
                initialQuestion?.takeIf { c.messages.isEmpty() }?.let { ask(it) }
            } catch (e: ApiException.Network) {
                // Offline: show the copy saved on this phone, read-only (p43).
                val c = saved?.get(conversationId)
                _state.update { it.copy(loading = false, offline = true, scope = c?.scope ?: it.scope, turns = c?.let(::turnsOf) ?: emptyList()) }
            } catch (e: ApiException.Http) {
                _state.update { it.copy(loading = false, notFound = e.status == 404) }
            }
        }
    }

    fun ask(question: String) {
        val q = question.trim()
        if (q.isEmpty() || state.value.answering) return
        stream(Turn(newClientMessageId(), q, AnswerState()), replaceLast = false)
    }

    /** Connection lost or provider error: ask again. A provider error keeps its id, so the server re-runs it. */
    fun retry() {
        val last = state.value.turns.lastOrNull() ?: return
        val sameId = last.answer.status == AnswerStatus.Error
        stream(Turn(if (sameId) last.clientMessageId else newClientMessageId(), last.question, AnswerState()), replaceLast = true)
    }

    fun keepPartial() = _state.update { it.copy(connectionLost = false) }

    fun feedback(turn: Turn, rating: String) {
        val id = turn.answer.messageId ?: return
        _state.update { s -> s.copy(turns = s.turns.map { if (it == turn) it.copy(feedback = rating) else it }) }
        viewModelScope.launch { runCatching { api.feedback(id, FeedbackRequest(rating)) } }
    }

    private fun stream(turn: Turn, replaceLast: Boolean) {
        job?.cancel()
        _state.update { s ->
            s.copy(turns = (if (replaceLast) s.turns.dropLast(1) else s.turns) + turn, connectionLost = false, offline = false)
        }
        job = viewModelScope.launch {
            try {
                api.ask(conversationId, turn.question, turn.clientMessageId).collect { e -> updateLast { it.reduce(e) } }
                // Stream ended without an end event: treat as interrupted.
                updateLast { if (it.status == AnswerStatus.Streaming) it.interrupted() else it }
                // Keep the finished answer readable offline.
                saved?.let { s -> runCatching { s.save(api.conversation(conversationId)) } }
            } catch (e: ApiException.Network) {
                val hadText = state.value.turns.last().answer.hasText
                updateLast { it.interrupted() }
                _state.update { it.copy(connectionLost = hadText, offline = !hadText) }
            } catch (e: ApiException.Http) {
                updateLast { it.copy(status = AnswerStatus.Error, error = app.docvault.data.ask.AskEvent.Error("HTTP_${e.status}", AskCopy.ERROR, retryable = e.status >= 500)) }
            }
        }
    }

    private fun turnsOf(c: ConversationDetailDto): List<Turn> {
        val questions = c.messages.filter { it.role == "user" }
        val answers = c.messages.filter { it.role == "assistant" }
        // Answers follow their question; a question without one was interrupted before it started.
        return questions.mapIndexed { i, q ->
            Turn(q.clientMessageId ?: q.id, q.content, answers.getOrNull(i)?.let(AnswerState::from) ?: AnswerState(status = AnswerStatus.Partial))
        }
    }

    private fun updateLast(f: (AnswerState) -> AnswerState) = _state.update { s ->
        if (s.turns.isEmpty()) s else s.copy(turns = s.turns.dropLast(1) + s.turns.last().let { it.copy(answer = f(it.answer)) })
    }
}

/** The last 20 conversations as JSON on this phone (Stage 7, p43 "Saved answers · available offline"). */
class SavedAnswers(private val store: OfflineStore) {
    suspend fun save(c: ConversationDetailDto) {
        if (c.messages.none { it.role == "assistant" }) return
        store.putSavedAnswer(SavedAnswer(c.id, ApiJson.encodeToString(ConversationDetailDto.serializer(), c), c.updatedAt), keep = KEEP)
    }

    suspend fun get(id: String): ConversationDetailDto? =
        store.savedAnswer(id)?.let { runCatching { ApiJson.decodeFromString(ConversationDetailDto.serializer(), it) }.getOrNull() }

    suspend fun list(): List<SavedConversation> = store.savedAnswers().mapNotNull { row ->
        runCatching { ApiJson.decodeFromString(ConversationDetailDto.serializer(), row.json) }.getOrNull()?.let { c ->
            SavedConversation(
                ConversationDto(c.id, c.scope, c.title, c.createdAt, c.updatedAt),
                c.messages.sumOf { m -> m.citations.count { !it.deleted } },
            )
        }
    }

    companion object {
        const val KEEP = 20
    }
}

/** UI text for Ask (product-design pp. 28–31). */
object AskCopy {
    const val GO_DEEPER = "Go deeper: research this"
    const val TITLE = "Ask"
    fun intro(n: Int) = "Answers come only from your ${if (n == 1) "1 document" else "$n documents"}, with citations you can open and check. If they don't contain the answer, we'll say so."
    const val TRY_ASKING = "Try asking, based on recent uploads"
    const val RECENT = "Recent conversations"
    const val PLACEHOLDER = "Ask about your documents…"
    const val FOLLOW_UP = "Ask a follow-up…"
    const val OFFLINE = "Ask needs a connection. Keyword search and your library still work."
    const val CONNECTION_REQUIRED = "Connection required"
    const val CONNECTION_REQUIRED_BODY = "Ask reads your documents on our servers, so it needs a connection. Your library and keyword search still work, and past answers are saved below."
    const val SEARCH_INSTEAD = "Search by keyword instead"
    const val SAVED = "Saved answers · available offline"
    fun citations(n: Int) = if (n == 1) "1 citation" else "$n citations"
    const val START_FAILED = "That conversation couldn't be started. Try again."
    fun answering(n: Int) = if (n == 1) "Answering from 1 passage…" else "Answering from $n passages…"
    const val SEARCHING = "Looking through your documents…"
    fun basedOn(passages: Int, documents: Int) =
        "Based on ${if (passages == 1) "1 passage" else "$passages passages"} from ${if (documents == 1) "1 document" else "$documents documents"}"
    const val NOT_FOUND_TITLE = "Not found in your documents"
    fun notFoundBody(scope: String) = "Nothing in $scope answers this. No answer was written, so there's nothing to guess from."
    fun checked(titles: List<String>) = "Closest documents checked: ${titles.joinToString(", ")}."
    const val SEARCH_ALL = "Ask across all documents instead"
    const val GAP_PREFIX = "Not found: "
    const val CONNECTION_LOST = "Connection lost while answering. The part above is grounded and kept; the rest wasn't written. Your question is saved."
    const val TRY_AGAIN = "Try again"
    const val KEEP_PARTIAL = "Keep partial answer"
    const val ERROR = "Answers aren't available right now. Try again in a moment."
    const val SOURCE_DELETED = "source deleted"
    const val PASSAGES_NOTE = "Exactly what the answer was written from — nothing else was used."
    const val CONVERSATION_GONE = "This conversation no longer exists."
}

/** Scope line under the title: "All documents · 42", "Finance · 12 documents", a document's title. */
fun scopeLabel(scope: ScopeDto, categories: List<CategoryDto>, documents: List<DocumentDto>): String = when (scope.type) {
    "category" -> categories.firstOrNull { it.id == scope.ids.firstOrNull() }?.let { "${it.name} · ${it.documentCount} documents" } ?: "One category"
    "document" -> documents.firstOrNull { it.id == scope.ids.firstOrNull() }?.title ?: "One document"
    "documents" -> "${scope.ids.size} documents"
    else -> "All documents · ${documents.size}"
}

/** Short scope for list rows ("Finance · 3 citations"): no counts. */
fun scopeShort(scope: ScopeDto, categories: List<CategoryDto>, documents: List<DocumentDto>): String = when (scope.type) {
    "category" -> categories.firstOrNull { it.id == scope.ids.firstOrNull() }?.name ?: "One category"
    "document" -> documents.firstOrNull { it.id == scope.ids.firstOrNull() }?.title ?: "One document"
    "documents" -> "${scope.ids.size} documents"
    else -> "All documents"
}

/** Scope name inside a sentence ("Nothing in Finance answers this"). */
fun scopeName(scope: ScopeDto, categories: List<CategoryDto>, documents: List<DocumentDto>): String = when (scope.type) {
    "category" -> categories.firstOrNull { it.id == scope.ids.firstOrNull() }?.name ?: "this category"
    "document" -> documents.firstOrNull { it.id == scope.ids.firstOrNull() }?.title ?: "this document"
    else -> "your documents"
}
