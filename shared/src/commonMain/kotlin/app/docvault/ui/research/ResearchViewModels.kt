package app.docvault.ui.research

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.remote.ApiException
import app.docvault.data.research.NoteDto
import app.docvault.data.research.ResearchApi
import app.docvault.data.research.ResearchDto
import app.docvault.data.research.SimilarListDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonPrimitive

data class ResearchState(
    val research: ResearchDto? = null,
    val error: String? = null,
    val busy: Boolean = false,
    val pdf: ByteArray? = null,
)

/** One report (SCR-p32–34): polls while it's being written. */
class ResearchViewModel(private val researchId: String, private val api: ResearchApi) : ViewModel() {
    private val _state = MutableStateFlow(ResearchState())
    val state: StateFlow<ResearchState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                load()
                val r = _state.value.research
                if (r != null && !r.active) break
                delay(POLL_MS)
            }
        }
    }

    private suspend fun load() {
        try {
            _state.update { it.copy(research = api.get(researchId), error = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            _state.update { it.copy(error = ResearchCopy.error(e)) }
        }
    }

    fun cancel() = act { api.cancel(researchId) }
    fun background() = act { api.background(researchId) }
    fun retry() {
        act { api.retry(researchId) }
        viewModelScope.launch {
            while (isActive) {
                delay(POLL_MS)
                load()
                if (_state.value.research?.active != true) break
            }
        }
    }

    fun saveNote() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                api.saveNote(researchId)
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(error = ResearchCopy.error(e)) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** Fetches the PDF; the screen hands it to the share sheet, then calls [pdfShared]. */
    fun sharePdf() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val bytes = api.pdf(researchId)
                _state.update { it.copy(pdf = bytes) }
            } catch (e: ApiException) {
                _state.update { it.copy(error = ResearchCopy.error(e)) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun pdfShared() = _state.update { it.copy(pdf = null) }

    private fun act(call: suspend () -> ResearchDto) {
        viewModelScope.launch {
            try {
                _state.update { it.copy(research = call(), error = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(error = ResearchCopy.error(e)) }
            }
        }
    }

    private companion object {
        const val POLL_MS = 2_000L
    }
}

/** Starts a report from an answer ("Go deeper"); a report already running is opened instead. */
class StartResearch(private val api: ResearchApi) {
    suspend fun goDeeper(messageId: String): Result<String> = try {
        Result.success(api.goDeeper(messageId).id)
    } catch (e: ApiException.Http) {
        val running = e.details?.get("researchId")?.jsonPrimitive?.content
        if (e.code == "RESEARCH_IN_PROGRESS" && running != null) Result.success(running) else Result.failure(Exception(ResearchCopy.error(e)))
    } catch (e: ApiException) {
        Result.failure(Exception(ResearchCopy.error(e)))
    }
}

data class NotesState(val notes: List<NoteDto>? = null, val query: String = "", val error: String? = null)

/** Research notes (RES-5): saved reports, searchable by their text. */
class NotesViewModel(private val api: ResearchApi) : ViewModel() {
    private val _state = MutableStateFlow(NotesState())
    val state: StateFlow<NotesState> = _state.asStateFlow()

    init {
        search("")
    }

    fun search(q: String) {
        _state.update { it.copy(query = q) }
        viewModelScope.launch {
            delay(if (q.isBlank()) 0 else 300)
            if (_state.value.query != q) return@launch
            try {
                _state.update { it.copy(notes = api.notes(q), error = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(error = ResearchCopy.error(e)) }
            }
        }
    }

    fun remove(id: String) {
        viewModelScope.launch {
            try {
                api.deleteNote(id)
                _state.update { s -> s.copy(notes = s.notes?.filterNot { it.id == id }) }
            } catch (e: ApiException) {
                _state.update { it.copy(error = ResearchCopy.error(e)) }
            }
        }
    }
}

data class SimilarState(val result: SimilarListDto? = null, val error: String? = null)

/** "Similar to …" (SRCH-12): online only, from the server's document vectors. */
class SimilarViewModel(private val documentId: String, private val api: ResearchApi) : ViewModel() {
    private val _state = MutableStateFlow(SimilarState())
    val state: StateFlow<SimilarState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                _state.value = SimilarState(api.similar(documentId))
            } catch (e: ApiException) {
                _state.value = SimilarState(error = ResearchCopy.error(e))
            }
        }
    }
}

object ResearchCopy {
    fun step(r: ResearchDto): String = when (r.status) {
        "queued" -> "Getting started"
        "decomposing" -> "Working out what to look for"
        "retrieving" -> "Finding passages in your documents"
        "writing" -> "Writing section ${minOf(r.sectionsDone + 1, r.subQuestions.size.coerceAtLeast(1))} of ${r.subQuestions.size.coerceAtLeast(1)}"
        "verifying" -> "Writing the overview and checking sources"
        else -> ""
    }

    /** Step rows for the progress screen: label and whether it's done, running or waiting. */
    fun steps(r: ResearchDto): List<Pair<String, Int>> {
        val order = listOf("decomposing", "retrieving", "writing", "verifying")
        val at = order.indexOf(r.status).let { if (r.status == "queued") 0 else it }
        return listOf(
            "Work out what to look for",
            "Find passages in your documents",
            if (r.subQuestions.isEmpty()) "Write each section" else "Write ${r.subQuestions.size} sections",
            "Write the overview and check sources",
        ).mapIndexed { i, label -> label to (if (i < at) DONE else if (i == at) RUNNING else WAITING) }
    }

    const val DONE = 2
    const val RUNNING = 1
    const val WAITING = 0

    fun eta(seconds: Int?): String? = when {
        seconds == null || seconds <= 0 -> null
        seconds < 60 -> "less than a minute left"
        else -> "about ${(seconds + 30) / 60} min left"
    }

    fun failedStep(step: String) = when (step) {
        "decompose" -> "while planning the report"
        "retrieve" -> "while finding passages"
        "write" -> "while writing the sections"
        else -> "while writing the overview"
    }

    fun retryLabel(step: String) = when (step) {
        "decompose" -> "Retry"
        "retrieve" -> "Retry finding passages"
        "write" -> "Retry writing"
        else -> "Retry the overview"
    }

    fun basedOn(sources: Int) = if (sources == 1) "Based on 1 document" else "Based on $sources documents"
    fun passages(n: Int) = if (n == 1) "1 passage" else "$n passages"

    const val NOT_FOUND = "Not found in your documents."
    const val BACKGROUND = "We'll send a notification when it's ready. Leaving this screen won't stop it."
    const val CANCEL_TITLE = "Cancel this report?"
    const val CANCEL_BODY = "What's been written so far is discarded."

    fun error(e: ApiException): String = when (e) {
        is ApiException.Network -> "No connection. Research needs the internet."
        is ApiException.Http -> when (e.code) {
            "QUOTA_EXCEEDED" -> "You've reached today's limit for research reports."
            "RESEARCH_IN_PROGRESS" -> "A report is already being written."
            "PDF_UNAVAILABLE" -> "The PDF couldn't be made right now. Try again."
            "RESEARCH_NOT_FOUND", "NOTE_NOT_FOUND" -> "That report no longer exists."
            "DOCUMENT_NOT_FOUND" -> "That document no longer exists."
            else -> "Something went wrong. Try again."
        }
    }
}
