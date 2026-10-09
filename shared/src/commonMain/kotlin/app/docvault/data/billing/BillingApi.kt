package app.docvault.data.billing

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import kotlinx.serialization.Serializable

@Serializable data class BillingConfigDto(val premiumProductId: String, val obfuscatedAccountId: String, val plan: String)
@Serializable data class VerifyPlayPurchaseRequest(val productId: String, val purchaseToken: String)
/** plan: free | premium; state: purchased | pending. */
@Serializable data class BillingStatusDto(val plan: String, val state: String)

class BillingApi(private val client: HttpClient) {
    suspend fun config(): BillingConfigDto = apiCall { client.get("v1/billing/config") }.bodyOrThrow()

    suspend fun verifyGooglePlay(productId: String, token: String): BillingStatusDto =
        apiCall { client.post("v1/billing/google-play/verify") { jsonBody(VerifyPlayPurchaseRequest(productId, token)) } }.bodyOrThrow()
}
