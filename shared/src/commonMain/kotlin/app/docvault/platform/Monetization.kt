package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The platform's in-app purchases (Google Play Billing on Android). */
interface StoreBilling {
    /** The localised price ("£4.99"), or null when the store can't sell it right now. */
    suspend fun price(productId: String): String?

    /** Opens the store's purchase sheet; [accountKey] ties the purchase to this DocVault account. */
    suspend fun buy(productId: String, accountKey: String): PurchaseOutcome

    /** Purchase tokens this store account already owns for [productId] (restore, retries). */
    suspend fun owned(productId: String): List<String>
}

sealed interface PurchaseOutcome {
    data class Purchased(val token: String) : PurchaseOutcome
    /** Paid by a slow method (e.g. cash at a shop): Premium arrives when it clears. */
    data class Pending(val token: String) : PurchaseOutcome
    data object Cancelled : PurchaseOutcome
    data class Failed(val reason: String) : PurchaseOutcome
}

/** Crash reports (Crashlytics on Android): off in debug builds, and when the user turns them off. */
interface CrashReporting {
    fun setEnabled(enabled: Boolean)
}

object NoCrashReporting : CrashReporting {
    override fun setEnabled(enabled: Boolean) = Unit
}

/**
 * A banner ad (AdMob on Android, nothing elsewhere yet). Asks for consent first where the law requires
 * it (Google's consent form), and shows nothing until ads may be requested.
 */
@Composable
expect fun AdBanner(unitId: String, modifier: Modifier = Modifier)

/** "Ad privacy choices" (change consent), when the user's region requires offering it; null otherwise. */
@Composable
expect fun rememberAdPrivacyOptions(): (() -> Unit)?
