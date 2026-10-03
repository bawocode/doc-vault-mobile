package app.docvault.data.auth

import app.docvault.data.remote.ApiException
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.toApiException
import io.ktor.client.HttpClient
import io.ktor.client.plugins.auth.authProvider
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

// DTOs mirror packages/contracts/openapi.json (checked by ContractFixturesTest).
@Serializable data class EmailStartRequest(val email: String)
@Serializable data class DeviceDto(val id: String, val platform: String, val appVersion: String? = null)
@Serializable data class EmailVerifyRequest(val email: String, val code: String, val device: DeviceDto)
@Serializable data class RefreshRequest(val refreshToken: String)
@Serializable data class UserSummaryDto(val id: String, val email: String)
@Serializable
data class SessionDto(
    val accessToken: String,
    val accessTokenExpiresAt: String,
    val refreshToken: String,
    val user: UserSummaryDto,
    val isNewUser: Boolean,
)
@Serializable
data class MeDto(
    val id: String,
    val email: String,
    val displayName: String? = null,
    val plan: String,
    val storageUsedBytes: Long,
    val storageQuotaBytes: Long? = null,
    val documentCount: Int,
    val researchNoteCount: Int,
    val signInMethods: List<String>,
)

/** The `/v1/auth/...` endpoints and `/v1/me`. Network failures become [ApiException.Network]. */
class AuthApi(private val client: HttpClient) {
    suspend fun startEmail(email: String): Unit = call { client.post("v1/auth/email/start") { json(EmailStartRequest(email)) } }.let { }

    suspend fun verifyEmail(email: String, code: String, device: DeviceDto): SessionDto =
        call { client.post("v1/auth/email/verify") { json(EmailVerifyRequest(email, code, device)) } }.bodyOrThrow()

    suspend fun logout(refreshToken: String) {
        call { client.post("v1/auth/logout") { json(RefreshRequest(refreshToken)) } }
    }

    suspend fun me(): MeDto = call { client.get("v1/me") }.bodyOrThrow()

    /** Drops cached bearer tokens in the Ktor Auth plugin (after sign-in/out). */
    fun resetAuthCache() {
        client.authProvider<BearerAuthProvider>()?.clearToken()
    }

    private suspend fun call(block: suspend () -> HttpResponse): HttpResponse {
        val response = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException.Network(e)
        }
        if (!response.status.isSuccess()) throw response.toApiException()
        return response
    }
}

private inline fun <reified T> io.ktor.client.request.HttpRequestBuilder.json(body: T) {
    contentType(ContentType.Application.Json)
    setBody(body)
}
