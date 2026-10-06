package app.docvault.data.privacy

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import kotlinx.serialization.Serializable

// DTOs mirror contracts/openapi.json (checked by ContractFixturesTest).
@Serializable data class CreateShareLinkRequest(val expiresInDays: Int)

@Serializable
data class ShareLinkDto(
    val id: String,
    val documentId: String,
    val documentTitle: String,
    val expiresAt: String,
    val active: Boolean,
    val useCount: Int,
    val createdAt: String,
)

@Serializable
data class CreatedShareLinkDto(
    val id: String,
    val documentId: String,
    val documentTitle: String,
    val expiresAt: String,
    val active: Boolean,
    val useCount: Int,
    val createdAt: String,
    /** Shown once: only a hash of its token is stored on the server. */
    val url: String,
)

@Serializable data class ShareLinkListDto(val items: List<ShareLinkDto>)

@Serializable
data class ExportProgressDto(
    val phase: String,
    val filesDone: Int,
    val filesTotal: Int,
    val bytesDone: Long,
    val bytesTotal: Long,
)

@Serializable
data class ExportDto(
    val id: String,
    /** queued · running · ready · failed · cancelled · expired */
    val status: String,
    val progress: ExportProgressDto,
    val downloadUrl: String?,
    val sizeBytes: Long?,
    val expiresAt: String?,
    val errorCode: String?,
    val createdAt: String,
) {
    val active get() = status == "queued" || status == "running"
}

@Serializable data class ExportListDto(val items: List<ExportDto>)
@Serializable data class ReauthVerifyRequest(val code: String)
@Serializable data class ReauthTokenDto(val reauthToken: String, val expiresAt: String)
@Serializable data class DeleteAccountRequest(val reauthToken: String, val confirm: String)
@Serializable data class DeletionReceiptDto(val reference: String)

/** Privacy and your data (PRIV-1…5): shared links, export, re-authentication and delete-all. */
class PrivacyApi(private val client: HttpClient) {
    suspend fun createShareLink(documentId: String, days: Int): CreatedShareLinkDto =
        apiCall { client.post("v1/documents/$documentId/share") { jsonBody(CreateShareLinkRequest(days)) } }.bodyOrThrow()

    suspend fun shareLinks(): List<ShareLinkDto> =
        apiCall { client.get("v1/share-links") }.bodyOrThrow<ShareLinkListDto>().items

    suspend fun revokeShareLink(id: String) {
        apiCall { client.delete("v1/share-links/$id") }
    }

    suspend fun startExport(): ExportDto = apiCall { client.post("v1/exports") }.bodyOrThrow()
    suspend fun exports(): List<ExportDto> = apiCall { client.get("v1/exports") }.bodyOrThrow<ExportListDto>().items
    suspend fun export(id: String): ExportDto = apiCall { client.get("v1/exports/$id") }.bodyOrThrow()
    suspend fun cancelExport(id: String): ExportDto = apiCall { client.post("v1/exports/$id/cancel") }.bodyOrThrow()
    suspend fun resumeExport(id: String): ExportDto = apiCall { client.post("v1/exports/$id/resume") }.bodyOrThrow()

    /** Emails a 6-digit code to the signed-in address. */
    suspend fun startReauth() {
        apiCall { client.post("v1/auth/reauth/start") }
    }

    suspend fun verifyReauth(code: String): ReauthTokenDto =
        apiCall { client.post("v1/auth/reauth/verify") { jsonBody(ReauthVerifyRequest(code)) } }.bodyOrThrow()

    suspend fun deleteAccount(reauthToken: String): DeletionReceiptDto =
        apiCall { client.post("v1/account/delete") { jsonBody(DeleteAccountRequest(reauthToken, "DELETE")) } }.bodyOrThrow()
}
