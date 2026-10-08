package app.docvault.data.intelligence

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import kotlinx.serialization.Serializable

/**
 * One item the document says, with the exact passage it came from (docs/plans/document-intelligence.md).
 * kind: date_event | amount | party | identifier | place | term | obligation | review_item.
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
    /** Fixed sentence for items to review and obligations ("Potentially important: …"). */
    val note: String? = null,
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

/** status: confirmed | dismissed | suggested (undo a dismissal). */
@Serializable
data class UpdateFactRequest(
    val status: String? = null,
    val valueText: String? = null,
    val valueDate: String? = null,
    val valueNum: Double? = null,
)

@Serializable data class PlanAmountDto(val op: String, val value: Double, val currency: String? = null, val percent: Boolean = false)
@Serializable data class PlanDateRangeDto(val from: String? = null, val to: String? = null)

/** How "Find anything" read the query (shown as "Understood: Insurance · Expiry dates"). */
@Serializable
data class QueryPlanDto(
    /** find | answer | list */
    val intent: String,
    val docTypes: List<String> = emptyList(),
    val factTypes: List<String> = emptyList(),
    val kinds: List<String> = emptyList(),
    val amount: PlanAmountDto? = null,
    val dateRange: PlanDateRangeDto? = null,
    val entities: List<String> = emptyList(),
    val text: String = "",
    val understood: List<String> = emptyList(),
    val confident: Boolean = false,
    /** rules | model */
    val source: String = "rules",
)

@Serializable data class FactHitDto(val documentId: String, val documentTitle: String, val docType: String? = null, val fact: FactDto)

@Serializable
data class FactSearchResponseDto(val plan: QueryPlanDto, val items: List<FactHitDto> = emptyList(), val documentCount: Int = 0)

class IntelligenceApi(private val client: HttpClient) {
    /** "Find anything": answers and matches from extracted facts. [deep] lets the model read the query (slow). */
    suspend fun searchFacts(q: String, today: String, deep: Boolean = false): FactSearchResponseDto =
        apiCall {
            client.get("v1/search/facts") {
                parameter("q", q)
                parameter("today", today)
                if (deep) parameter("deep", "true")
            }
        }.bodyOrThrow()

    suspend fun forDocument(documentId: String, includeDismissed: Boolean = false): IntelligenceDto =
        apiCall {
            client.get("v1/documents/$documentId/intelligence") { if (includeDismissed) parameter("includeDismissed", "true") }
        }.bodyOrThrow()

    suspend fun update(factId: String, request: UpdateFactRequest): FactDto =
        apiCall { client.patch("v1/facts/$factId") { jsonBody(request) } }.bodyOrThrow()
}
