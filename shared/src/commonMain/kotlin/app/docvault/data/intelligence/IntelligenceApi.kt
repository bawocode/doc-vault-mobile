package app.docvault.data.intelligence

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.patch
import kotlinx.serialization.Serializable

/**
 * One item the document says, with the exact passage it came from (docs/plans/document-intelligence.md).
 * kind: date_event | amount | party | identifier | term | obligation | review_item.
 */
@Serializable
data class FactDto(
    val id: String,
    val kind: String,
    val type: String,
    val label: String,
    val valueText: String,
    val valueDate: String? = null,
    val valueNum: Double? = null,
    val currency: String? = null,
    val unit: String? = null,
    val quote: String,
    val page: Int,
    val charStart: Int,
    val charEnd: Int,
    val confidence: Double,
    val needsReview: Boolean,
    /** suggested | confirmed | edited | dismissed */
    val status: String,
    /** Suggested reminder lead times in days (date facts only), most useful first. */
    val leadDays: List<Int>? = null,
)

@Serializable data class EntityRefDto(val id: String, val name: String, val kind: String, val role: String? = null)

@Serializable
data class IntelligenceDto(
    val documentId: String,
    /** pending | done | failed | not_applicable */
    val status: String,
    val docType: String? = null,
    val facts: List<FactDto> = emptyList(),
    val entities: List<EntityRefDto> = emptyList(),
)

@Serializable
data class UpdateFactRequest(
    val status: String? = null,
    val valueText: String? = null,
    val valueDate: String? = null,
    val valueNum: Double? = null,
)

class IntelligenceApi(private val client: HttpClient) {
    suspend fun forDocument(documentId: String): IntelligenceDto =
        apiCall { client.get("v1/documents/$documentId/intelligence") }.bodyOrThrow()

    suspend fun update(factId: String, request: UpdateFactRequest): FactDto =
        apiCall { client.patch("v1/facts/$factId") { jsonBody(request) } }.bodyOrThrow()
}
