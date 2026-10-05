package app.docvault.data.ask

/** A citation chip's data; [deleted] chips render disabled as "source deleted" (ASK-14). */
data class Citation(
    val index: Int,
    val chunkId: String,
    val documentId: String,
    val documentTitle: String?,
    val page: Int?,
    val quote: String?,
    val headingPath: List<String>,
    val range: IntRange?,
    val deleted: Boolean = false,
)

sealed interface AnswerPart {
    data class Text(val text: String) : AnswerPart
    data class Chip(val index: Int) : AnswerPart
    /** "Not found: …" — what the documents don't cover, shown amber. */
    data class Gap(val text: String) : AnswerPart
}

enum class AnswerStatus { Streaming, Complete, NotFound, Partial, Error }

/** One answer as the screen shows it, built from stream events or from a saved message. */
data class AnswerState(
    val messageId: String? = null,
    val passageCount: Int = 0,
    val documentCount: Int = 0,
    val parts: List<AnswerPart> = emptyList(),
    val citations: Map<Int, Citation> = emptyMap(),
    val status: AnswerStatus = AnswerStatus.Streaming,
    val basedOn: BasedOnDto? = null,
    val checked: List<CheckedDocumentDto> = emptyList(),
    val retrieved: List<RetrievedDto> = emptyList(),
    val error: AskEvent.Error? = null,
) {
    val hasText: Boolean get() = parts.any { it is AnswerPart.Text }
    val plainText: String get() = parts.joinToString("") {
        when (it) { is AnswerPart.Text -> it.text; is AnswerPart.Gap -> "\nNot found: ${it.text}"; is AnswerPart.Chip -> "" }
    }.trim()

    fun reduce(e: AskEvent): AnswerState = when (e) {
        is AskEvent.Start -> copy(messageId = e.messageId, passageCount = e.passageCount, documentCount = e.documentCount)
        is AskEvent.Text -> {
            val last = parts.lastOrNull()
            copy(parts = if (last is AnswerPart.Text) parts.dropLast(1) + AnswerPart.Text(last.text + e.delta) else parts + AnswerPart.Text(e.delta))
        }
        is AskEvent.Cite -> copy(
            parts = parts + AnswerPart.Chip(e.index),
            citations = citations + (e.index to (citations[e.index] ?: Citation(
                e.index, e.chunkId, e.documentId, e.documentTitle, e.page, e.quote, e.headingPath, e.charRange.toRange(),
            ))),
        )
        is AskEvent.Gap -> copy(parts = parts + AnswerPart.Gap(e.text))
        is AskEvent.End -> copy(
            status = when (e.status) { "not_found" -> AnswerStatus.NotFound; "partial" -> AnswerStatus.Partial; else -> AnswerStatus.Complete },
            basedOn = e.basedOn,
            checked = e.checkedDocuments.orEmpty(),
            parts = if (e.status == "not_found") emptyList() else parts,
        )
        is AskEvent.Error -> copy(status = AnswerStatus.Error, error = e)
    }

    /** The connection dropped mid-answer: keep what arrived (the server saved the same as partial). */
    fun interrupted(): AnswerState = copy(status = AnswerStatus.Partial)

    companion object {
        fun from(m: MessageDto): AnswerState = AnswerState(
            messageId = m.id,
            passageCount = m.retrieved.size,
            documentCount = m.retrieved.map { it.documentId }.distinct().size,
            parts = m.segments.mapNotNull { s ->
                when (s.type) {
                    "text" -> s.text?.let { AnswerPart.Text(it) }
                    "cite" -> s.index?.let { AnswerPart.Chip(it) }
                    "gap" -> s.text?.let { AnswerPart.Gap(it) }
                    else -> null
                }
            },
            citations = m.citations.associate { c ->
                c.index to Citation(c.index, c.chunkId, c.documentId, c.documentTitle, c.page, c.quote, c.headingPath, c.charRange?.toRange(), c.deleted)
            },
            status = when (m.status) {
                "not_found" -> AnswerStatus.NotFound
                "partial" -> AnswerStatus.Partial
                "error" -> AnswerStatus.Error
                else -> AnswerStatus.Complete
            },
            basedOn = m.basedOn,
            checked = m.checkedDocuments,
            retrieved = m.retrieved,
        )
    }
}

private fun List<Int>.toRange(): IntRange? = if (size == 2 && this[1] > this[0]) this[0] until this[1] else null
