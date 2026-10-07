package app.docvault.ui.adaptive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace

/** How a list-detail screen splits; null = one pane (phones, small tablets). */
data class ListDetailSplit(val listWidthDp: Float, val gapDp: Float = 0f)

/**
 * Material 3 list-detail: on expanded windows the list and the open document sit side by side.
 * Book posture puts the split on the fold. [contentLeftDp] is where this screen starts in the window
 * (after the navigation rail); [contentWidthDp] is its width.
 */
fun listDetailSplit(info: AdaptiveInfo, contentLeftDp: Float, contentWidthDp: Float): ListDetailSplit? {
    val fold = info.fold
    return when {
        info.book && fold != null && fold.startDp - contentLeftDp >= 280f ->
            ListDetailSplit(fold.startDp - contentLeftDp, fold.endDp - fold.startDp)
        info.width == WidthClass.Expanded -> ListDetailSplit((contentWidthDp * 0.4f).coerceIn(360f, 440f))
        else -> null
    }
}

/**
 * Hosts a list and, on large screens, the selected document beside it. [selectedId] is the document
 * open in the detail pane; when the window becomes too small for two panes, [onCollapseToSingle]
 * hands it over (the caller opens it full screen).
 */
@Composable
fun ListDetail(
    selectedId: String?,
    onCollapseToSingle: (String) -> Unit,
    list: @Composable (twoPane: Boolean) -> Unit,
    detail: @Composable (id: String, widthDp: Float) -> Unit,
) {
    val info = rememberAdaptiveInfo()
    val density = LocalDensity.current
    var left by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { left = with(density) { it.positionInWindow().x.toDp().value } }) {
        val split = listDetailSplit(info, left, maxWidth.value)
        LaunchedEffect(split == null, selectedId) { if (split == null && selectedId != null) onCollapseToSingle(selectedId) }
        if (split == null) {
            list(false)
        } else {
            val c = DocVaultTheme.colors
            val total = maxWidth.value
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(split.listWidthDp.dp).fillMaxHeight()) { list(true) }
                if (split.gapDp > 0f) Spacer(Modifier.width(split.gapDp.dp)) else Box(Modifier.width(1.dp).fillMaxHeight().background(c.borderDefault))
                val detailWidth = total - split.listWidthDp - maxOf(split.gapDp, 1f)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (selectedId != null) detail(selectedId, detailWidth) else EmptyDetail()
                }
            }
        }
    }
}

@Composable
private fun EmptyDetail() {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxSize().background(c.bgCanvas).padding(DvSpace.s7),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).background(c.brandTint, RoundedCornerShape(DvRadius.lg)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Document, contentDescription = null, tint = c.brandPrimary)
        }
        Text("Choose a document", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4))
        Text(
            "It opens here, next to your list.",
            style = DocVaultTheme.type.bodySmall, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = DvSpace.s1),
        )
    }
}
