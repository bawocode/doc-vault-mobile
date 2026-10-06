package app.docvault.ui.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Drag a card onto a category tile (CAT-4, Stage 11). */
class CardDragTest {
    private val card = CardModel.Uploading("d1", "Lease.pdf", "pdf", hasLocalThumb = false, meta = "", paused = false, waitingForNetwork = false, failure = null, fraction = 0f)
    private val finance = Rect(0f, 1000f, 300f, 1150f)
    private val work = Rect(320f, 1000f, 620f, 1150f)

    @Test fun dropOnATileMovesToThatCategory() {
        val s = CardDragState()
        s.start(card, Offset(100f, 200f))
        s.placeTile("finance", finance); s.placeTile("work", work)
        s.move(Offset(300f, 850f)) // to (400, 1050): over Work
        assertTrue(s.moving)
        assertEquals("work", s.target())
        assertEquals(card to "work", s.drop())
        assertNull(s.card, "the drag is over")
    }

    @Test fun dropAnywhereElseDoesNothing() {
        val s = CardDragState()
        s.start(card, Offset(100f, 200f))
        s.placeTile("finance", finance)
        s.move(Offset(0f, 400f))
        assertNull(s.drop())
    }

    @Test fun aLongPressThatBarelyMovesIsStillTheMenuNotADrag() {
        val s = CardDragState()
        s.start(card, Offset(100f, 1050f)) // starts over a tile, but hasn't moved past the slop
        s.placeTile("finance", finance)
        s.move(Offset(5f, 5f))
        assertFalse(s.moving)
        assertNull(s.drop())
    }

    @Test fun hitTestUsesTileBounds() {
        val tiles = mapOf("finance" to finance, "work" to work)
        assertEquals("finance", CardDragState.tileAt(tiles, Offset(10f, 1010f)))
        assertNull(CardDragState.tileAt(tiles, Offset(310f, 1010f)), "the gap between tiles")
    }
}
