package app.docvault.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace

enum class BannerTone { Info, Success, Warning, Error }

/**
 * Banner (DS-3): tinted background, icon + bold lead + sentence. Errors are announced assertively
 * by screen readers, everything else politely (DS-3 snackbar/banner rules).
 */
@Composable
fun DvBanner(lead: String, message: String, tone: BannerTone, modifier: Modifier = Modifier) {
    val c = DocVaultTheme.colors
    val tint = when (tone) {
        BannerTone.Info -> c.infoTint
        BannerTone.Success -> c.successTint
        BannerTone.Warning -> c.warningTint
        BannerTone.Error -> c.errorTint
    }
    Row(
        modifier
            .fillMaxWidth()
            .background(tint.background, RoundedCornerShape(DvRadius.lg))
            .padding(DvSpace.s4)
            .semantics { liveRegion = if (tone == BannerTone.Error) LiveRegionMode.Assertive else LiveRegionMode.Polite },
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            if (tone == BannerTone.Error || tone == BannerTone.Warning) DvIcons.Alert else DvIcons.Info,
            contentDescription = null,
            tint = tint.content,
            modifier = Modifier.size(20.dp),
        )
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(lead) }
                append(" ")
                append(message)
            },
            style = DocVaultTheme.type.bodySmall,
            color = tint.content,
            modifier = Modifier.padding(start = DvSpace.s3),
        )
    }
}
