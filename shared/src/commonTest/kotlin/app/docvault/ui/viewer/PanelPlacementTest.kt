package app.docvault.ui.viewer

import app.docvault.ui.adaptive.AdaptiveInfo
import app.docvault.ui.adaptive.Fold
import app.docvault.ui.adaptive.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where Highlights & notes and the Summary go, by window (Material 3 adaptive, 2026-10-07). */
class PanelPlacementTest {
    @Test fun phonesKeepSheets() {
        assertEquals(PanelPlacement.Sheet, PanelPlacement.of(AdaptiveInfo(411f, 891f)))
        assertEquals(WidthClass.Compact, AdaptiveInfo(411f, 891f).width)
    }

    @Test fun tabletsAndLandscapeGetASidePanel() {
        assertEquals(PanelPlacement.Side(360f), PanelPlacement.of(AdaptiveInfo(1280f, 800f)), "tablet landscape")
        assertEquals(PanelPlacement.Side(320f), PanelPlacement.of(AdaptiveInfo(800f, 1280f)), "tablet portrait")
        assertEquals(PanelPlacement.Side(360f), PanelPlacement.of(AdaptiveInfo(891f, 411f)), "phone landscape")
        assertEquals(PanelPlacement.Sheet, PanelPlacement.of(AdaptiveInfo(640f, 900f)), "too narrow to share")
    }

    @Test fun bookPostureSplitsAtTheFold() {
        val info = AdaptiveInfo(841f, 701f, Fold(vertical = true, startDp = 418f, endDp = 423f, separating = true))
        assertEquals(PanelPlacement.BesideFold(418f, 418f), PanelPlacement.of(info))
    }

    @Test fun tabletopPutsThePanelBelowTheFold() {
        val info = AdaptiveInfo(841f, 701f, Fold(vertical = false, startDp = 348f, endDp = 352f, separating = true), tabletop = true)
        assertEquals(PanelPlacement.BelowFold(348f), PanelPlacement.of(info))
    }

    @Test fun aFlatUnfoldedFoldableIsJustATablet() {
        // Fully open: the fold isn't separating, so it's ignored.
        val info = AdaptiveInfo(841f, 701f, Fold(vertical = true, startDp = 420f, endDp = 420f, separating = false))
        assertEquals(PanelPlacement.Side(360f), PanelPlacement.of(info))
    }
}
