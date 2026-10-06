package app.docvault.data.ask

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Ask DTOs (api-contract §Ask; openapi.json). */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ScopeDto(
    val type: String,
    // Always sent: the server requires `ids` (empty for "all"), and defaults are otherwise omitted.
    @EncodeDefault val ids: List<String> = emptyList(),
) {
    companion object {
        val All = ScopeDto("all")
        fun category(id: String) = ScopeDto("category", listOf(id))
        fun document(id: String) = ScopeDto("document", listOf(id))
    }
}

@Serializable data class CreateConversationRequest(val scope: ScopeDto)

@Serializable
data class ConversationDto(
    val id: String,
    val scope: ScopeDto,
    val title: String? = null,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable data class ConversationListDto(val items: List<ConversationDto>, val nextCursor: String? = null)

@Serializable
data class CitationDto(
    val index: Int,
    val chunkId: String,
    val documentId: String,
    val documentTitle: String? = null,
    val page: Int? = null,
    val quote: String? = null,
    val headingPath: List<String> = emptyList(),
    val charRange: List<Int>? = null,
    /** The cited document was deleted: a disabled "source deleted" chip (ASK-14). */
    val deleted: Boolean = false,
)

@Serializable data class SegmentDto(val type: String, val text: String? = null, val index: Int? = null)
@Serializable data class RetrievedDto(val n: Int, val chunkId: String, val documentId: String, val cited: Boolean)
@Serializable data class BasedOnDto(val passages: Int, val documents: Int)
@Serializable data class CheckedDocumentDto(val id: String, val title: String)

@Serializable
data class MessageDto(
    val id: String,
    val role: String,
    val status: String,
    val content: String,
    val segments: List<SegmentDto> = emptyList(),
    val citations: List<CitationDto> = emptyList(),
    val retrieved: List<RetrievedDto> = emptyList(),
    val basedOn: BasedOnDto? = null,
    val checkedDocuments: List<CheckedDocumentDto> = emptyList(),
    val clientMessageId: String? = null,
    val createdAt: String,
)

@Serializable
data class ConversationDetailDto(
    val id: String,
    val scope: ScopeDto,
    val title: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val messages: List<MessageDto>,
)

@Serializable data class AskRequest(val question: String, val clientMessageId: String)
@Serializable data class FeedbackRequest(val rating: String, val citationIndex: Int? = null, val reason: String? = null)
@Serializable data class AskSuggestionDto(val text: String, val documentId: String)
@Serializable data class AskSuggestionsDto(val questions: List<AskSuggestionDto>)

/** One event of the answer stream (packages/contracts/schemas/ask-stream.schema.json). */
@Serializable
sealed interface AskEvent {
    @Serializable @SerialName("message.start")
    data class Start(val messageId: String, val passageCount: Int, val documentCount: Int) : AskEvent

    @Serializable @SerialName("text")
    data class Text(val delta: String) : AskEvent

    @Serializable @SerialName("cite")
    data class Cite(
        val index: Int,
        val chunkId: String,
        val documentId: String,
        val documentTitle: String,
        val page: Int,
        val quote: String,
        val headingPath: List<String> = emptyList(),
        val charRange: List<Int>,
    ) : AskEvent

    @Serializable @SerialName("gap")
    data class Gap(val text: String) : AskEvent

    @Serializable @SerialName("message.end")
    data class End(
        val status: String,
        val basedOn: BasedOnDto,
        val checkedDocuments: List<CheckedDocumentDto>? = null,
    ) : AskEvent

    @Serializable @SerialName("error")
    data class Error(val code: String, val message: String, val retryable: Boolean) : AskEvent
}
