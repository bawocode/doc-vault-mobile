package app.docvault.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.docvault.ui.adaptive.AdaptiveInfo
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace

/** Where the viewer shows Highlights & notes and the Summary (Material 3 supporting pane). */
sealed interface PanelPlacement {
    /** Phones: modal sheets, as before. */
    data object Sheet : PanelPlacement
    /** Tablets, unfolded foldables, landscape: a collapsible pane beside the pages. */
    data class Side(val widthDp: Float) : PanelPlacement
    /** Book posture: the pages on one side of the fold, the pane on the other, never across it. */
    data class BesideFold(val pagesWidthDp: Float, val panelWidthDp: Float) : PanelPlacement
    /** Tabletop posture: the pages above the fold, the pane on the lower half. */
    data class BelowFold(val pagesHeightDp: Float) : PanelPlacement

    companion object {
        fun of(info: AdaptiveInfo): PanelPlacement {
            val fold = info.fold
            return when {
                info.tabletop && fold != null && !fold.vertical -> BelowFold(fold.startDp)
                info.book && fold != null -> BesideFold(fold.startDp, info.widthDp - fold.endDp)
                info.widthDp >= 840f -> Side(360f)
                info.widthDp >= 700f -> Side(320f)
                else -> Sheet
            }
        }
    }
}

enum class PanelTab(val label: String) { Notes("Highlights & notes"), Summary("Summary"), Details("Details") }

/** The pane: a tab row, a collapse button, and the tab's content. */
@Composable
fun ViewerPanel(
    tab: PanelTab,
    onTab: (PanelTab) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = DocVaultTheme.colors
    Column(modifier.background(c.bgSurface).border(1.dp, c.borderDefault)) {
        Row(Modifier.fillMaxWidth().padding(start = DvSpace.s3, end = DvSpace.s1, top = DvSpace.s1), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).background(c.bgSubtle, RoundedCornerShape(DvRadius.md)).padding(3.dp)) {
                PanelTab.entries.forEach { t ->
                    val on = t == tab
                    Box(
                        Modifier.weight(1f).heightIn(min = 40.dp)
                            .background(if (on) c.bgSurface else Color.Transparent, RoundedCornerShape(DvRadius.sm))
                            .clickable(role = Role.Tab) { onTab(t) }
                            .semantics { selected = on },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t.label, style = DocVaultTheme.type.label, color = if (on) c.textPrimary else c.textSecondary, maxLines = 1)
                    }
                }
            }
            IconButton(onClick = onCollapse) { Icon(DvIcons.Chevron, contentDescription = "Hide panel", tint = c.textSecondary) }
        }
        Box(Modifier.fillMaxSize().padding(top = DvSpace.s2)) { content() }
    }
}

/** Notes tab: the list, or one highlight's details with a way back to the list. */
@Composable
fun NotesPanelContent(
    items: List<app.docvault.data.highlights.HighlightDto>,
    selected: app.docvault.data.highlights.HighlightDto?,
    onOpen: (app.docvault.data.highlights.HighlightDto) -> Unit,
    onBackToList: () -> Unit,
    onColor: (app.docvault.data.highlights.HighlightColor) -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = DocVaultTheme.colors
    if (selected == null) {
        HighlightsList(items, onOpen, inset = DvSpace.s4, modifier = Modifier.fillMaxSize())
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            TextButton(onClick = onBackToList, modifier = Modifier.padding(start = DvSpace.s1)) {
                Text("‹ All highlights", style = DocVaultTheme.type.label, color = c.brandPrimary)
            }
            HighlightDetail(selected, onColor, onEditNote, onDelete, horizontalPadding = DvSpace.s4)
        }
    }
}

@Composable
fun PanelHeading(text: String) {
    Text(text, style = DocVaultTheme.type.section, color = DocVaultTheme.colors.textPrimary, modifier = Modifier.semantics { heading() })
}
