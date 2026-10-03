package app.docvault.data.auth

import app.docvault.data.remote.ApiException
import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.plugins.auth.authProvider
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.request.get
import io.ktor.client.request.post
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
    suspend fun startEmail(email: String): Unit = apiCall { client.post("v1/auth/email/start") { jsonBody(EmailStartRequest(email)) } }.let { }

    suspend fun verifyEmail(email: String, code: String, device: DeviceDto): SessionDto =
        apiCall { client.post("v1/auth/email/verify") { jsonBody(EmailVerifyRequest(email, code, device)) } }.bodyOrThrow()

    suspend fun logout(refreshToken: String) {
        apiCall { client.post("v1/auth/logout") { jsonBody(RefreshRequest(refreshToken)) } }
    }

    suspend fun me(): MeDto = apiCall { client.get("v1/me") }.bodyOrThrow()

    /** Drops cached bearer tokens in the Ktor Auth plugin (after sign-in/out). */
    fun resetAuthCache() {
        client.authProvider<BearerAuthProvider>()?.clearToken()
    }
}

