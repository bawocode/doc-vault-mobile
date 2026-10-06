package app.docvault.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.docvault.data.documents.CategoryDto
import app.docvault.ui.categories.categoryTint
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import kotlin.math.roundToInt

/**
 * Drag a card onto a category tile to move it (CAT-4, P3). Long-press a card and move: a tray of
 * category tiles appears; dropping on one moves the document there. Touch only — "Move to category…"
 * in the card menu and Select mode is the accessible path, so the tray is hidden from TalkBack.
 * Positions are in root coordinates.
 */
class CardDragState {
    var card by mutableStateOf<CardModel?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    private var start = Offset.Zero

    /** Past the slop: the tray is showing and the long-press menu is closed. */
    val moving: Boolean get() = card != null && (pointer - start).getDistance() > SLOP_PX
    private val tiles = mutableStateMapOf<String, Rect>()

    fun start(card: CardModel, at: Offset) { this.card = card; start = at; pointer = at }
    fun move(by: Offset) { pointer += by }
    fun cancel() { card = null; tiles.clear() }

    fun placeTile(categoryId: String, bounds: Rect) { tiles[categoryId] = bounds }

    /** The tile under the finger, or null. */
    fun target(): String? = if (!moving) null else tileAt(tiles, pointer)

    /** Ends the drag; returns (card, category) when it was dropped on a tile. */
    fun drop(): Pair<CardModel, String>? {
        val hit = card?.let { c -> target()?.let { c to it } }
        cancel()
        return hit
    }

    companion object {
        const val SLOP_PX = 24f

        /** Pure hit test, for tests: the tile whose bounds contain the point. */
        fun tileAt(tiles: Map<String, Rect>, point: Offset): String? = tiles.entries.firstOrNull { it.value.contains(point) }?.key
    }
}

/** The finger's "ghost": the card title in a pill, just above the finger so it isn't hidden. */
@Composable
fun DragGhost(state: CardDragState, origin: Offset) {
    val card = state.card ?: return
    if (!state.moving) return
    val c = DocVaultTheme.colors
    Text(
        card.title,
        style = DocVaultTheme.type.bodySmall,
        color = c.textOnBrand,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .offset { IntOffset((state.pointer.x - origin.x).roundToInt() - 40, (state.pointer.y - origin.y).roundToInt() - 140) }
            .widthIn(max = 240.dp)
            .background(c.brandPrimary, RoundedCornerShape(DvRadius.pill))
            .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2)
            .clearAndSetSemantics {},
    )
}

/** Drop targets: every category as a tile, the one under the finger highlighted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DropTray(state: CardDragState, categories: List<CategoryDto>, modifier: Modifier = Modifier) {
    if (!state.moving) return
    val c = DocVaultTheme.colors
    val target = state.target()
    Column(
        modifier.fillMaxWidth()
            .background(c.bgSurface, RoundedCornerShape(topStart = DvRadius.sheet, topEnd = DvRadius.sheet))
            .border(1.dp, c.borderDefault, RoundedCornerShape(topStart = DvRadius.sheet, topEnd = DvRadius.sheet))
            .padding(DvSpace.s4)
            .clearAndSetSemantics {},
    ) {
        Text(
            if (categories.isEmpty()) "No categories yet — create one in Categories" else "Drop on a category to move it",
            style = DocVaultTheme.type.label,
            color = c.textSecondary,
            modifier = Modifier.padding(bottom = DvSpace.s3),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
            categories.forEach { cat ->
                val tint = categoryTint(cat.colorKey)
                val over = cat.id == target
                Text(
                    if (cat.parentId != null) "› ${cat.name}" else cat.name,
                    style = DocVaultTheme.type.body,
                    color = if (over) c.textOnBrand else tint.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .onGloballyPositioned { state.placeTile(cat.id, it.boundsInRoot()) }
                        .heightIn(min = 56.dp)
                        .widthIn(min = 96.dp, max = 200.dp)
                        .background(if (over) c.brandPrimary else tint.background, RoundedCornerShape(DvRadius.md))
                        .border(if (over) 2.dp else 0.dp, c.borderFocus.copy(alpha = if (over) 1f else 0f), RoundedCornerShape(DvRadius.md))
                        .padding(horizontal = DvSpace.s4, vertical = DvSpace.s4),
                )
            }
        }
    }
}
