package app.docvault.platform

import android.content.Context
import co.touchlab.kermit.Logger
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Google Play Billing for Premium (a one-time product). The phone only collects the purchase token;
 * the server verifies it with Google and acknowledges it (BillingApi), so nothing is granted here.
 */
class PlayStoreBilling(context: Context) : StoreBilling {
    private var pending: CompletableDeferred<PurchaseOutcome>? = null
    private val connecting = Mutex()

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener { result, purchases -> pending?.complete(outcome(result, purchases)) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private suspend fun connected(): Boolean = connecting.withLock {
        if (client.isReady) return@withLock true
        suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }
                override fun onBillingServiceDisconnected() = Unit
            })
        }
    }

    private suspend fun product(productId: String): ProductDetails? {
        if (!connected()) return null
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(productId).setProductType(BillingClient.ProductType.INAPP).build()),
        ).build()
        val r = client.queryProductDetails(params)
        return r.productDetailsList?.firstOrNull()
    }

    override suspend fun price(productId: String): String? =
        runCatching { product(productId)?.oneTimePurchaseOfferDetails?.formattedPrice }.getOrNull()

    override suspend fun buy(productId: String, accountKey: String): PurchaseOutcome {
        val details = product(productId) ?: return PurchaseOutcome.Failed("The store can't sell this right now. Check that Google Play is signed in and up to date.")
        val activity = CurrentActivity.activity ?: return PurchaseOutcome.Failed("Open DocVault and try again.")
        val wait = CompletableDeferred<PurchaseOutcome>().also { pending = it }
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()))
            .setObfuscatedAccountId(accountKey)
            .build()
        val launch = client.launchBillingFlow(activity, flow)
        if (launch.responseCode != BillingClient.BillingResponseCode.OK) {
            pending = null
            return if (launch.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
                owned(productId).firstOrNull()?.let { PurchaseOutcome.Purchased(it) } ?: PurchaseOutcome.Failed("Already bought: use Restore purchase.")
            } else PurchaseOutcome.Failed(launch.debugMessage.ifBlank { "The store couldn't start the purchase." })
        }
        return wait.await().also { pending = null }
    }

    override suspend fun owned(productId: String): List<String> {
        if (!connected()) return emptyList()
        val r = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build())
        return r.purchasesList.filter { productId in it.products && it.purchaseState != Purchase.PurchaseState.UNSPECIFIED_STATE }.map { it.purchaseToken }
    }

    private fun outcome(result: BillingResult, purchases: List<Purchase>?): PurchaseOutcome {
        val p = purchases?.firstOrNull()
        return when {
            result.responseCode == BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseOutcome.Cancelled
            result.responseCode != BillingClient.BillingResponseCode.OK || p == null -> {
                Logger.w { "billing: ${result.responseCode} ${result.debugMessage}" }
                PurchaseOutcome.Failed("The purchase didn't go through. You haven't been charged.")
            }
            p.purchaseState == Purchase.PurchaseState.PENDING -> PurchaseOutcome.Pending(p.purchaseToken)
            else -> PurchaseOutcome.Purchased(p.purchaseToken)
        }
    }
}
