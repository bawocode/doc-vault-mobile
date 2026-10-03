package app.docvault.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

@Serializable
internal data class ReadinessDto(val status: String, val checks: Map<String, String> = emptyMap())

sealed interface ServerStatus {
    data object Ready : ServerStatus
    /** Server answered but a dependency is down; names only, as the API exposes them. */
    data class Degraded(val failing: List<String>) : ServerStatus
    data object Unreachable : ServerStatus
}

/** `GET /health/ready` (api-contract.md, Health). Used by the debug diagnostics row in Stage 0. */
class HealthApi(private val client: HttpClient) {
    suspend fun ready(): ServerStatus =
        try {
            val response = client.get("health/ready")
            when (response.status) {
                HttpStatusCode.OK -> ServerStatus.Ready
                HttpStatusCode.ServiceUnavailable ->
                    ServerStatus.Degraded(response.body<ReadinessDto>().checks.filterValues { it != "ok" }.keys.sorted())
                else -> ServerStatus.Unreachable
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ServerStatus.Unreachable
        }
}
