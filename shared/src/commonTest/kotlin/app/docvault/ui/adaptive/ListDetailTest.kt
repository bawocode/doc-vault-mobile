package app.docvault.ui.adaptive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** When documents open beside the list (Material 3 list-detail). */
class ListDetailTest {
    @Test fun phonesAndSmallTabletsUseOnePane() {
        assertNull(listDetailSplit(AdaptiveInfo(411f, 891f), 0f, 411f))
        assertNull(listDetailSplit(AdaptiveInfo(800f, 1280f), 80f, 720f), "tablet portrait: one pane")
    }

    @Test fun expandedWindowsSplitAboutTwoFifths() {
        assertEquals(ListDetailSplit(440f), listDetailSplit(AdaptiveInfo(1280f, 800f), 80f, 1200f))
        assertEquals(ListDetailSplit(360f), listDetailSplit(AdaptiveInfo(860f, 600f), 80f, 780f), "never narrower than 360")
    }

    @Test fun bookPostureSplitsOnTheFold() {
        val info = AdaptiveInfo(841f, 701f, Fold(vertical = true, startDp = 418f, endDp = 423f, separating = true))
        assertEquals(ListDetailSplit(338f, 5f), listDetailSplit(info, 80f, 761f))
    }
}
