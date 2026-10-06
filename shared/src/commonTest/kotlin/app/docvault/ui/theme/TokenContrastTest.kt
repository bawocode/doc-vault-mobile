package app.docvault.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A11Y-1 / DS-2: every text-on-background pair used by the design meets WCAG 2.2 AA (4.5:1 for body
 * and label text). Also guards the dark-theme proposals that the token JSON doesn't specify.
 */
class TokenContrastTest {
    private fun assertAA(name: String, fg: Color, bg: Color, min: Double = 4.5) {
        val ratio = contrastRatio(fg, bg)
        assertTrue(ratio >= min, "$name contrast ${round(ratio * 100) / 100} < $min")  // no String.format in common code
    }

    private fun checkTheme(theme: String, c: DvColors) {
        for ((bgName, bg) in listOf("surface" to c.bgSurface, "canvas" to c.bgCanvas, "subtle" to c.bgSubtle)) {
            assertAA("$theme textPrimary/$bgName", c.textPrimary, bg)
            assertAA("$theme textBody/$bgName", c.textBody, bg)
            assertAA("$theme textSecondary/$bgName", c.textSecondary, bg)
        }
        assertAA("$theme brandPrimary/surface (links, selected tab)", c.brandPrimary, c.bgSurface)
        assertAA("$theme textOnBrand/brandPrimary (primary button)", c.textOnBrand, c.brandPrimary)
        assertAA("$theme brandPressed/brandTint (citation chip)", c.brandPressed, c.brandTint)
        assertAA("$theme textPrimary/highlightPassage", c.textPrimary, c.highlightPassage)
        // Stage 11 audit: pairs found on screen that weren't covered.
        assertAA("$theme PDF badge", c.textOnBrand, c.statusError)
        assertAA("$theme DOCX badge", c.textOnBrand, c.statusInfo)
        assertAA("$theme brandPrimary/brandTint (Review on the suggestion row)", c.brandPrimary, c.brandTint)
        for ((n, t) in listOf("success" to c.successTint, "warning" to c.warningTint, "error" to c.errorTint, "info" to c.infoTint)) {
            assertAA("$theme $n tint", t.content, t.background)
        }
        for ((cat, t) in c.category) assertAA("$theme category $cat", t.content, t.background)
        // UI boundaries (focus ring, status icons) need 3:1 (WCAG 1.4.11).
        assertAA("$theme focus ring", c.borderFocus, c.bgSurface, min = 3.0)
        for ((n, s) in listOf("success" to c.statusSuccess, "warning" to c.statusWarning, "error" to c.statusError, "info" to c.statusInfo)) {
            assertAA("$theme status $n icon", s, c.bgSurface, min = 3.0)
        }
    }

    @Test fun lightThemePairsMeetAA() = checkTheme("light", LightColors)

    @Test fun darkThemePairsMeetAA() = checkTheme("dark", DarkColors)

    @Test fun neverFallsBelowTheRatiosPublishedInTheDesign() {
        // DS-2 publishes ratios for key pairs. Computed with the WCAG formula they are all slightly
        // *higher* than published (brand 6.08 vs 5.7, text/primary 17.4 vs 16.6, body 9.95 vs 9.6,
        // secondary 5.68 vs 5.1) — the design's numbers are conservative. Treat them as floors.
        val published = listOf(
            Triple("brand/primary", LightColors.brandPrimary, 5.7),
            Triple("text/primary", LightColors.textPrimary, 16.6),
            Triple("text/body", LightColors.textBody, 9.6),
            Triple("text/secondary", LightColors.textSecondary, 5.1),
        )
        for ((name, color, floor) in published) {
            val ratio = contrastRatio(color, Color.White)
            assertTrue(ratio >= floor, "$name on white: published $floor:1, computed $ratio")
        }
    }
}
