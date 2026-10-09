package app.docvault.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.docvault.data.billing.CrashSettings
import app.docvault.data.billing.Premium
import app.docvault.platform.CrashReporting
import app.docvault.platform.rememberAdPrivacyOptions
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.getKoin

/**
 * Premium (decision 2026-10-09): a one-time purchase that removes ads on every phone signed in to the
 * account. The server confirms it with the store; Restore re-checks purchases made earlier.
 */
@Composable
fun PremiumSection() {
    val c = DocVaultTheme.colors
    val premium = koinInject<Premium>()
    val plan by premium.plan.collectAsState(null)
    val price by premium.price.collectAsState()
    val status by premium.status.collectAsState()
    val scope = rememberCoroutineScope()
    if (plan == null || !premium.available && plan != "premium") return
    LaunchedEffect(plan) { if (plan == "free") premium.loadPrice() }
    Column(
        Modifier.fillMaxWidth().padding(bottom = DvSpace.s4)
            .background(c.brandTint, RoundedCornerShape(DvRadius.md)).border(1.dp, c.brandTintBorder, RoundedCornerShape(DvRadius.md))
            .padding(DvSpace.s4),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s2),
    ) {
        if (plan == "premium") {
            Text("Premium · no ads", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            Text("Thank you for supporting DocVault. Ads are off on every phone you sign in to.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
            return@Column
        }
        Text("Remove ads", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text("One payment, no subscription. Ads disappear on every phone you sign in to.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
        when (val s = status) {
            Premium.Status.Working -> Text("Confirming with the store…", style = DocVaultTheme.type.meta, color = c.textSecondary)
            Premium.Status.Pending -> Text("Payment received but not cleared yet. Ads go away as soon as it clears.", style = DocVaultTheme.type.meta, color = c.statusWarning)
            is Premium.Status.Failed -> Text(s.message, style = DocVaultTheme.type.meta, color = c.statusError)
            else -> Unit
        }
        DvButton(
            price?.let { "Remove ads · $it" } ?: "Remove ads",
            { scope.launch { premium.buy() } },
            enabled = status != Premium.Status.Working,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { scope.launch { premium.restore() } }, enabled = status != Premium.Status.Working) {
                Text("Restore purchase", style = DocVaultTheme.type.label, color = c.brandPrimary)
            }
            if (premium.canSimulate) TextButton(onClick = { scope.launch { premium.simulatePurchase() } }) {
                Text("Debug: simulate purchase", style = DocVaultTheme.type.label, color = c.textSecondary)
            }
        }
    }
}

/** "Ad privacy choices" (where the law requires offering it) and "Send crash reports". */
@Composable
fun AdsAndCrashRows() {
    val c = DocVaultTheme.colors
    val koin = getKoin()
    val premium = koinInject<Premium>()
    val plan by premium.plan.collectAsState(null)
    val privacy = rememberAdPrivacyOptions()
    if (privacy != null && plan == "free") {
        Column(
            Modifier.fillMaxWidth().background(c.bgSurface).clickable(role = Role.Button, onClick = privacy)
                .padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s3),
        ) {
            Text("Ad privacy choices", style = DocVaultTheme.type.body, color = c.textPrimary)
            Text("Change whether ads may use your data", style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
    }
    if (koin.getOrNull<CrashReporting>() == null) return // this platform doesn't send crash reports yet
    val settings = koinInject<CrashSettings>()
    val on by settings.enabled.collectAsState()
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().background(c.bgSurface)
            .toggleable(value = on, role = Role.Switch, onValueChange = { v -> scope.launch { settings.set(v) } })
            .padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Send crash reports", style = DocVaultTheme.type.body, color = c.textPrimary)
            Text("What went wrong and the phone model. Never your documents or email.", style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
        Switch(
            checked = on, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = c.brandPrimary, uncheckedThumbColor = c.textSecondary, uncheckedTrackColor = c.bgSubtle, uncheckedBorderColor = c.textSecondary),
        )
    }
}
