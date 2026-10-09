package app.docvault.data.billing

import app.docvault.data.remote.ApiException
import app.docvault.platform.PurchaseOutcome
import app.docvault.platform.StoreBilling
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Premium removes ads: a one-time store purchase, checked by the server and recorded on the account
 * (so it follows the account to other phones). The phone never decides on its own.
 */
class Premium(
    private val api: BillingApi,
    /** Null where the platform has no store billing yet (iOS for now). */
    private val store: StoreBilling?,
    /** The signed-in account's plan ("free" | "premium"); null when signed out or not loaded yet. */
    val plan: Flow<String?>,
    /** Re-reads the account (GET /v1/me) after a purchase so the plan updates everywhere. */
    private val refreshAccount: suspend () -> Unit,
    /** Debug builds only: lets the dev server's fake verifier stand in for the Play Store. */
    val canSimulate: Boolean = false,
) {
    sealed interface Status {
        data object Idle : Status
        data object Working : Status
        data object Done : Status
        /** Paid, but the payment hasn't cleared yet. */
        data object Pending : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()
    private val _price = MutableStateFlow<String?>(null)
    val price: StateFlow<String?> = _price.asStateFlow()
    val available: Boolean get() = store != null || canSimulate
    private val lock = Mutex()

    suspend fun loadPrice() {
        val s = store ?: return
        runCatching { s.price(api.config().premiumProductId) }.onSuccess { p -> _price.value = p }
    }

    suspend fun buy() = lock.withLock {
        val s = store ?: return@withLock fail("Purchases aren't available on this device.")
        _status.value = Status.Working
        try {
            val config = api.config()
            when (val o = s.buy(config.premiumProductId, config.obfuscatedAccountId)) {
                is PurchaseOutcome.Purchased -> verify(config.premiumProductId, o.token)
                is PurchaseOutcome.Pending -> { verify(config.premiumProductId, o.token); _status.value = Status.Pending }
                PurchaseOutcome.Cancelled -> _status.value = Status.Idle
                is PurchaseOutcome.Failed -> fail(o.reason)
            }
        } catch (e: ApiException) {
            fail(messageFor(e))
        }
    }

    /** "Restore purchase": the store's owned purchases, checked again by the server. */
    suspend fun restore(silent: Boolean = false) = lock.withLock {
        val s = store ?: return@withLock if (!silent) fail("Purchases aren't available on this device.") else Unit
        if (!silent) _status.value = Status.Working
        try {
            val config = api.config()
            if (config.plan == "premium") { if (!silent) _status.value = Status.Done; return@withLock }
            val tokens = s.owned(config.premiumProductId)
            if (tokens.isEmpty()) { if (!silent) fail("No purchase found for the store account on this phone."); return@withLock }
            var premium = false
            for (t in tokens) premium = (runCatching { api.verifyGooglePlay(config.premiumProductId, t) }.getOrNull()?.plan == "premium") || premium
            refreshAccount()
            if (!silent) _status.value = if (premium) Status.Done else Status.Pending
        } catch (e: ApiException) {
            if (!silent) fail(messageFor(e))
        }
    }

    /** Debug builds against the dev server only (its fake verifier); production servers refuse it. */
    suspend fun simulatePurchase() = lock.withLock {
        if (!canSimulate) return@withLock
        _status.value = Status.Working
        try {
            val config = api.config()
            verify(config.premiumProductId, "fake:purchased:${config.obfuscatedAccountId}")
        } catch (e: ApiException) {
            fail(messageFor(e))
        }
    }

    fun dismissStatus() = _status.update { if (it is Status.Working) it else Status.Idle }

    private suspend fun verify(productId: String, token: String) {
        val r = api.verifyGooglePlay(productId, token)
        refreshAccount()
        _status.value = if (r.plan == "premium") Status.Done else Status.Pending
    }

    private fun fail(message: String) { _status.value = Status.Failed(message) }

    private fun messageFor(e: ApiException) = when {
        e is ApiException.Network -> "You're offline. Your purchase is safe; try Restore when you're back online."
        e is ApiException.Http && e.code == "PURCHASE_IN_USE" -> "This purchase is already linked to another DocVault account."
        e is ApiException.Http && e.code == "PURCHASE_OTHER_ACCOUNT" -> "This purchase belongs to another DocVault account."
        e is ApiException.Http && e.code == "PURCHASE_CANCELLED" -> "This purchase was cancelled or refunded."
        else -> "Couldn't confirm the purchase right now. It's safe; try Restore in a moment."
    }

    companion object {
        /** Ads show only to signed-in free accounts, once the plan is known (never flash for Premium). */
        fun adsVisible(plan: String?): Boolean = plan == "free"
    }
}
