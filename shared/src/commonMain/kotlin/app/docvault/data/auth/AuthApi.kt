package app.docvault.data.auth

import app.docvault.data.remote.ApiException
import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.plugins.auth.authProvider
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import app.docvault.data.remote.ApiJson
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.Serializable

// DTOs mirror contracts/openapi.json (checked by ContractFixturesTest).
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
    val settings: MeSettings = MeSettings(),
)

@Serializable data class MeSettings(val notifications: NotificationSettings = NotificationSettings())

/** Server-side switches; null = default (on). */
@Serializable
data class NotificationSettings(
    val documentReady: Boolean? = null,
    val researchFinished: Boolean? = null,
    val showTitles: Boolean? = null,
)

@Serializable data class AuthProvidersDto(val methods: List<String>)
@Serializable data class OidcSignInRequest(val idToken: String, val nonce: String, val device: DeviceDto)
@Serializable data class PasskeyLoginOptionsDto(val challengeId: String, val options: JsonObject)
@Serializable data class PasskeyLoginRequest(val challengeId: String, val response: JsonObject, val device: DeviceDto)
@Serializable data class PasskeyRegisterRequest(val response: JsonObject, val label: String? = null)
@Serializable data class PasskeyDto(val id: String, val label: String? = null, val createdAt: String, val lastUsedAt: String? = null)
@Serializable data class PasskeyListDto(val items: List<PasskeyDto>)

/** The `/v1/auth/...` endpoints and `/v1/me`. Network failures become [ApiException.Network]. */
class AuthApi(private val client: HttpClient) {
    suspend fun startEmail(email: String): Unit = apiCall { client.post("v1/auth/email/start") { jsonBody(EmailStartRequest(email)) } }.let { }

    suspend fun verifyEmail(email: String, code: String, device: DeviceDto): SessionDto =
        apiCall { client.post("v1/auth/email/verify") { jsonBody(EmailVerifyRequest(email, code, device)) } }.bodyOrThrow()

    suspend fun logout(refreshToken: String) {
        apiCall { client.post("v1/auth/logout") { jsonBody(RefreshRequest(refreshToken)) } }
    }

    suspend fun me(): MeDto = apiCall { client.get("v1/me") }.bodyOrThrow()

    /** Sign-in methods this server has switched on (Stage 9); the app hides the rest. */
    suspend fun providers(): List<String> = apiCall { client.get("v1/auth/providers") }.bodyOrThrow<AuthProvidersDto>().methods

    suspend fun google(idToken: String, nonce: String, device: DeviceDto): SessionDto =
        apiCall { client.post("v1/auth/google") { jsonBody(OidcSignInRequest(idToken, nonce, device)) } }.bodyOrThrow()

    suspend fun passkeyLoginOptions(): PasskeyLoginOptionsDto = apiCall { client.post("v1/auth/passkey/login/options") }.bodyOrThrow()

    suspend fun passkeyLogin(challengeId: String, response: JsonObject, device: DeviceDto): SessionDto =
        apiCall { client.post("v1/auth/passkey/login/verify") { jsonBody(PasskeyLoginRequest(challengeId, response, device)) } }.bodyOrThrow()

    suspend fun passkeyRegisterOptions(): JsonObject = apiCall { client.post("v1/auth/passkey/register/options") }.bodyOrThrow()

    suspend fun passkeyRegister(response: JsonObject, label: String?): PasskeyDto =
        apiCall { client.post("v1/auth/passkey/register/verify") { jsonBody(PasskeyRegisterRequest(response, label)) } }.bodyOrThrow()

    suspend fun passkeys(): List<PasskeyDto> = apiCall { client.get("v1/auth/passkeys") }.bodyOrThrow<PasskeyListDto>().items

    suspend fun removePasskey(id: String) {
        apiCall { client.delete("v1/auth/passkeys/$id") }
    }

    /** This phone's push token (null clears it) and app version. Built by hand: null must be sent. */
    suspend fun putDevice(installId: String, platform: String, pushToken: String?, appVersion: String) {
        val body = buildJsonObject {
            put("platform", platform)
            put("pushToken", pushToken?.let(::JsonPrimitive) ?: JsonNull)
            put("appVersion", appVersion)
        }
        apiCall { client.put("v1/devices/$installId") { jsonBody(body) } }
    }

    /** PATCH /v1/me notification switches; returns the updated account. */
    suspend fun updateNotifications(settings: NotificationSettings): MeDto =
        apiCall { client.patch("v1/me") { jsonBody(buildJsonObject { put("settings", buildJsonObject { put("notifications", ApiJson.encodeToJsonElement(NotificationSettings.serializer(), settings)) }) }) } }.bodyOrThrow()

    /** Drops cached bearer tokens in the Ktor Auth plugin (after sign-in/out). */
    fun resetAuthCache() {
        client.authProvider<BearerAuthProvider>()?.clearToken()
    }
}

