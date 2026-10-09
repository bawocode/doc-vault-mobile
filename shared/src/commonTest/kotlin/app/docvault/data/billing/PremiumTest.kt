package app.docvault.data.billing

import app.docvault.data.remote.createHttpClient
import app.docvault.platform.PurchaseOutcome
import app.docvault.platform.StoreBilling
import app.docvault.testing.FakeApi
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PremiumTest {
    private val api = FakeApi()
    private val plan = MutableStateFlow<String?>("free")
    private var refreshed = 0
    private val store = FakeStore()
    private val premium = Premium(BillingApi(createHttpClient("http://api.test/", api.engine)), store, plan, refreshAccount = { refreshed++ })

    class FakeStore : StoreBilling {
        var next: PurchaseOutcome = PurchaseOutcome.Cancelled
        var owned = emptyList<String>()
        var boughtWith: Pair<String, String>? = null
        override suspend fun price(productId: String) = "£4.99"
        override suspend fun buy(productId: String, accountKey: String): PurchaseOutcome { boughtWith = productId to accountKey; return next }
        override suspend fun owned(productId: String) = owned
    }

    private fun config(plan: String = "free") {
        api.routes["GET /v1/billing/config"] = { respond("""{"premiumProductId":"premium_lifetime","obfuscatedAccountId":"k123","plan":"$plan"}""", HttpStatusCode.OK, FakeApi.JSON) }
    }
    private fun verifyReplies(plan: String, state: String) {
        api.routes["POST /v1/billing/google-play/verify"] = { respond("""{"plan":"$plan","state":"$state"}""", HttpStatusCode.OK, FakeApi.JSON) }
    }

    @Test fun aPurchaseIsConfirmedByTheServerThenTheAccountIsRefreshed() = runTest {
        config(); verifyReplies("premium", "purchased")
        store.next = PurchaseOutcome.Purchased("tok-1")
        premium.buy()
        assertEquals("premium_lifetime" to "k123", store.boughtWith, "the purchase carries the account key")
        assertTrue(api.bodyOf(api.requests.last()).contains(""""purchaseToken":"tok-1""""))
        assertEquals(Premium.Status.Done, premium.status.value)
        assertEquals(1, refreshed)
    }

    @Test fun cancelledPendingAndRefusedPurchases() = runTest {
        config()
        store.next = PurchaseOutcome.Cancelled
        premium.buy()
        assertEquals(Premium.Status.Idle, premium.status.value)
        assertEquals(0, api.count("POST /v1/billing/google-play/verify"))

        verifyReplies("free", "pending")
        store.next = PurchaseOutcome.Pending("tok-p")
        premium.buy()
        assertEquals(Premium.Status.Pending, premium.status.value)

        api.routes["POST /v1/billing/google-play/verify"] = { respond(FakeApi.error("PURCHASE_IN_USE"), HttpStatusCode.Conflict, FakeApi.JSON) }
        store.next = PurchaseOutcome.Purchased("tok-x")
        premium.buy()
        assertEquals(Premium.Status.Failed("This purchase is already linked to another DocVault account."), premium.status.value)
    }

    @Test fun restoreChecksOwnedPurchasesAndSilentRestoreStaysQuiet() = runTest {
        config(); verifyReplies("premium", "purchased")
        store.owned = listOf("old-token")
        premium.restore()
        assertEquals(Premium.Status.Done, premium.status.value)
        assertEquals(1, api.count("POST /v1/billing/google-play/verify"))

        // Already premium on the server: nothing to check.
        config("premium")
        premium.restore(silent = true)
        assertEquals(1, api.count("POST /v1/billing/google-play/verify"))

        // Nothing owned: silent restore says nothing; an explicit one explains.
        config(); store.owned = emptyList(); premium.dismissStatus()
        premium.restore(silent = true)
        assertEquals(Premium.Status.Idle, premium.status.value)
        premium.restore()
        assertTrue(premium.status.value is Premium.Status.Failed)
    }

    @Test fun adsOnlyForKnownFreeAccounts() {
        assertTrue(Premium.adsVisible("free"))
        assertFalse(Premium.adsVisible("premium"))
        assertFalse(Premium.adsVisible(null), "never flash an ad before the plan is known")
    }
}
