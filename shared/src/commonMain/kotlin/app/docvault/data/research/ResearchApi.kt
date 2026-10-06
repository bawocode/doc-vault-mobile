package app.docvault.data.research

import app.docvault.data.ask.AnswerPart
import app.docvault.data.ask.AnswerState
import app.docvault.data.ask.AnswerStatus
import app.docvault.data.ask.CheckedDocumentDto
import app.docvault.data.ask.Citation
import app.docvault.data.ask.CitationDto
import app.docvault.data.ask.ScopeDto
import app.docvault.data.ask.SegmentDto
import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.statement.readRawBytes
import kotlinx.serialization.Serializable

// DTOs mirror contracts/openapi.json (checked by ContractFixturesTest).
@Serializable
data class StartResearchRequest(val question: String? = null, val scope: ScopeDto? = null, val messageId: String? = null)

@Serializable
data class ResearchPartDto(
    val heading: String,
    val status: String,
    val segments: List<SegmentDto> = emptyList(),
    val citations: List<CitationDto> = emptyList(),
)

@Serializable data class ResearchSourceDto(val documentId: String, val title: String? = null, val passages: Int)
@Serializable data class ResearchReportDto(val overview: ResearchPartDto, val sections: List<ResearchPartDto>, val sources: List<ResearchSourceDto>)

@Serializable
data class ResearchDto(
    val id: String,
    val question: String,
    val scope: ScopeDto,
    /** queued · decomposing · retrieving · writing · verifying · complete · failed · cancelled */
    val status: String,
    val step: String,
    val subQuestions: List<String> = emptyList(),
    val sectionsDone: Int = 0,
    val passagesFound: Int = 0,
    val documentsUsed: List<CheckedDocumentDto> = emptyList(),
    val etaSeconds: Int? = null,
    val report: ResearchReportDto? = null,
    val errorCode: String? = null,
    val background: Boolean = false,
    val noteId: String? = null,
    val createdAt: String,
    val completedAt: String? = null,
) {
    val active get() = status in setOf("queued", "decomposing", "retrieving", "writing", "verifying")
}

@Serializable data class ResearchListDto(val items: List<ResearchDto>)
@Serializable data class SaveNoteRequest(val title: String? = null)

@Serializable
data class NoteDto(
    val id: String,
    val researchId: String,
    val title: String,
    val snippet: String? = null,
    val sources: List<CheckedDocumentDto> = emptyList(),
    val createdAt: String,
)

@Serializable data class NoteListDto(val items: List<NoteDto>)
@Serializable data class SimilarDocumentDto(val id: String, val title: String, val similarity: Double)
@Serializable data class SimilarListDto(val items: List<SimilarDocumentDto>, val status: String)

/** Research (RES-1…6) and Similar documents (SRCH-12). */
class ResearchApi(private val client: HttpClient) {
    suspend fun start(question: String, scope: ScopeDto? = null): ResearchDto =
        apiCall { client.post("v1/research") { jsonBody(StartResearchRequest(question = question, scope = scope)) } }.bodyOrThrow()

    /** "Go deeper" on an answer: the server takes the question and scope from its conversation. */
    suspend fun goDeeper(messageId: String): ResearchDto =
        apiCall { client.post("v1/research") { jsonBody(StartResearchRequest(messageId = messageId)) } }.bodyOrThrow()

    suspend fun get(id: String): ResearchDto = apiCall { client.get("v1/research/$id") }.bodyOrThrow()
    suspend fun list(): List<ResearchDto> = apiCall { client.get("v1/research") }.bodyOrThrow<ResearchListDto>().items
    suspend fun cancel(id: String): ResearchDto = apiCall { client.post("v1/research/$id/cancel") }.bodyOrThrow()
    suspend fun retry(id: String): ResearchDto = apiCall { client.post("v1/research/$id/retry") }.bodyOrThrow()
    suspend fun background(id: String): ResearchDto = apiCall { client.post("v1/research/$id/background") }.bodyOrThrow()
    suspend fun saveNote(id: String): NoteDto = apiCall { client.post("v1/research/$id/note") { jsonBody(SaveNoteRequest()) } }.bodyOrThrow()

    suspend fun notes(query: String? = null): List<NoteDto> =
        apiCall { client.get("v1/research-notes") { query?.takeIf { it.isNotBlank() }?.let { parameter("q", it) } } }.bodyOrThrow<NoteListDto>().items

    suspend fun deleteNote(id: String) {
        apiCall { client.delete("v1/research-notes/$id") }
    }

    /** The report PDF (RES-6), rendered on the server. */
    suspend fun pdf(id: String): ByteArray = apiCall { client.get("v1/research/$id/pdf") }.readRawBytes()

    suspend fun similar(documentId: String): SimilarListDto = apiCall { client.get("v1/documents/$documentId/similar") }.bodyOrThrow()
}

/** A report part rendered with the Ask answer views (same chips, gap lines and viewer links). */
fun ResearchPartDto.toAnswer(): AnswerState = AnswerState(
    parts = segments.mapNotNull { s ->
        when (s.type) {
            "text" -> s.text?.let { AnswerPart.Text(it) }
            "cite" -> s.index?.let { AnswerPart.Chip(it) }
            "gap" -> s.text?.let { AnswerPart.Gap(it.removePrefix("NOT_FOUND:").trim()) }
            else -> null
        }
    },
    citations = citations.associate { c ->
        c.index to Citation(
            c.index, c.chunkId, c.documentId, c.documentTitle, c.page, c.quote, c.headingPath,
            c.charRange?.takeIf { it.size == 2 && it[1] > it[0] }?.let { it[0] until it[1] }, c.deleted,
        )
    },
    status = if (status == "complete") AnswerStatus.Complete else AnswerStatus.NotFound,
)
