package app.docvault.ui.ads

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.docvault.data.billing.Premium
import app.docvault.di.AppConfig
import app.docvault.platform.AdBanner
import org.koin.compose.koinInject

/**
 * The banner at the bottom of list screens (Library, Search, Categories) for free accounts. Never in a
 * document, the viewer, Ask, sign-in or settings (decision 2026-10-09).
 */
@Composable
fun AdSlot(modifier: Modifier = Modifier) {
    val premium = koinInject<Premium>()
    val config = koinInject<AppConfig>()
    val plan by premium.plan.collectAsState(null)
    val unit = config.adBannerUnitId ?: return
    if (Premium.adsVisible(plan)) AdBanner(unit, modifier.fillMaxWidth())
}
