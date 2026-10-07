package app.docvault.data.highlights

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.put
import kotlinx.serialization.Serializable

/** Highlight colours, as the server stores them; the viewer maps each to a theme colour. */
enum class HighlightColor(val key: String, val label: String) {
    Yellow("yellow", "Yellow"), Green("green", "Green"), Blue("blue", "Blue"), Pink("pink", "Pink"), Purple("purple", "Purple");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: Yellow
    }
}

/** A highlighted passage and its optional note; the note's title is the highlighted text. */
@Serializable
data class HighlightDto(
    val id: String,
    val documentId: String,
    val page: Int,
    val startOffset: Int,
    val endOffset: Int,
    val text: String,
    val color: String = "yellow",
    val note: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable data class HighlightListDto(val items: List<HighlightDto>)

@Serializable
data class SaveHighlightRequest(
    val documentId: String,
    val page: Int,
    val startOffset: Int,
    val endOffset: Int,
    val text: String,
    val color: String,
    val note: String? = null,
)

class HighlightsApi(private val client: HttpClient) {
    suspend fun list(documentId: String): List<HighlightDto> =
        apiCall { client.get("v1/documents/$documentId/highlights") }.bodyOrThrow<HighlightListDto>().items

    suspend fun save(h: HighlightDto): HighlightDto =
        apiCall {
            client.put("v1/highlights/${h.id}") {
                jsonBody(SaveHighlightRequest(h.documentId, h.page, h.startOffset, h.endOffset, h.text, h.color, h.note))
            }
        }.bodyOrThrow()

    suspend fun delete(id: String) {
        apiCall { client.delete("v1/highlights/$id") }
    }
}
