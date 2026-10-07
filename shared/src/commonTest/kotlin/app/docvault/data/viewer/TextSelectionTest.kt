package app.docvault.data.viewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextSelectionTest {
    // "The rent is\n£1,250 monthly": two lines, three words then two.
    private val page = LayoutPage(
        n = 2, w = 600.0, h = 800.0,
        text = "The rent is\n£1,250 monthly",
        words = listOf(
            listOf(0.0, 3.0, 0.10, 0.10, 0.18, 0.13),
            listOf(4.0, 8.0, 0.20, 0.10, 0.30, 0.13),
            listOf(9.0, 11.0, 0.32, 0.10, 0.36, 0.13),
            listOf(12.0, 18.0, 0.10, 0.15, 0.22, 0.18),
            listOf(19.0, 26.0, 0.24, 0.15, 0.40, 0.18),
        ),
    )

    @Test fun pressingAWordPicksIt() {
        assertEquals(1, TextSelection.wordAt(page, 0.25f, 0.12f))
        assertEquals(1, TextSelection.wordAt(page, 0.305f, 0.12f), "just outside, within slop")
        assertNull(TextSelection.wordAt(page, 0.9f, 0.9f), "nowhere near text")
    }

    @Test fun draggingSelectsWholeWordsInEitherDirectionAcrossLines() {
        val down = TextSelection.between(page, 1, 3)
        assertEquals(PageSelection(2, 4, 18), down)
        assertEquals(down, TextSelection.between(page, 3, 1))
        assertEquals("rent is £1,250", TextSelection.text(page, down))
    }

    @Test fun tappingAHighlightFindsIt() {
        val ranges = listOf(Triple(2, 0, 3), Triple(2, 12, 26), Triple(3, 0, 3))
        assertEquals(1, TextSelection.hit(page, ranges, 0.30f, 0.16f))
        assertEquals(0, TextSelection.hit(page, ranges, 0.12f, 0.11f))
        assertNull(TextSelection.hit(page, ranges, 0.34f, 0.11f), "'is' isn't highlighted")
        assertEquals(0, TextSelection.hit(page, ranges, 0.12f, 0.138f), "a fingertip just below the line still counts")
    }
}
