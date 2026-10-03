package app.docvault.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design tokens, transcribed 1:1 from the handoff token JSON (Product Design HO-3, DS-2).
 * Screens reference semantic tokens only — never raw hex (DSN-1).
 */
data class DvColors(
    val brandPrimary: Color,
    val brandPressed: Color,
    val brandTint: Color,
    val brandTintBorder: Color,
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgSubtle: Color,
    val borderDefault: Color,
    val borderFocus: Color,
    val textPrimary: Color,
    val textBody: Color,
    val textSecondary: Color,
    val textOnBrand: Color,
    val statusSuccess: Color,
    val statusWarning: Color,
    val statusError: Color,
    val statusInfo: Color,
    val successTint: TintPair,
    val warningTint: TintPair,
    val errorTint: TintPair,
    val infoTint: TintPair,
    val highlightPassage: Color,
    val highlightPassageActive: Color,
    val category: Map<CategoryColor, TintPair>,
)

/** Background tint + foreground ink, always used together. */
data class TintPair(val background: Color, val content: Color)

/** The eight category swatches (DS-2); stored server-side as `color_key`. */
enum class CategoryColor(val key: String) {
    Work("work"), Finance("finance"), Personal("personal"), Manuals("manuals"),
    Research("research"), Teal("teal"), Rose("rose"), Slate("slate"),
}

val LightColors = DvColors(
    brandPrimary = Color(0xFF3157D5),
    brandPressed = Color(0xFF2443AE),
    brandTint = Color(0xFFEEF2FF),
    brandTintBorder = Color(0xFFC9D4F7),
    bgCanvas = Color(0xFFF7F8FA),
    bgSurface = Color(0xFFFFFFFF),
    bgSubtle = Color(0xFFF1F3F6),
    borderDefault = Color(0xFFE2E6EC),
    borderFocus = Color(0xFF3157D5),
    textPrimary = Color(0xFF171A21),
    textBody = Color(0xFF3C4350),
    textSecondary = Color(0xFF606775),
    textOnBrand = Color(0xFFFFFFFF),
    statusSuccess = Color(0xFF16845B),
    statusWarning = Color(0xFFA96508),
    statusError = Color(0xFFC43D45),
    statusInfo = Color(0xFF2864B4),
    successTint = TintPair(Color(0xFFE6F4EE), Color(0xFF15603F)),
    warningTint = TintPair(Color(0xFFFBEFE0), Color(0xFF7A4A06)),
    errorTint = TintPair(Color(0xFFFBE9EA), Color(0xFF8E2A31)),
    infoTint = TintPair(Color(0xFFE8F0FA), Color(0xFF1D4A86)),
    highlightPassage = Color(0xFFFFF1B8),
    highlightPassageActive = Color(0xFFF7C948),
    category = mapOf(
        CategoryColor.Work to TintPair(Color(0xFFEEF2FF), Color(0xFF2443AE)),
        CategoryColor.Finance to TintPair(Color(0xFFE6F4EE), Color(0xFF15603F)),
        CategoryColor.Personal to TintPair(Color(0xFFFBEFE0), Color(0xFF7A4A06)),
        CategoryColor.Manuals to TintPair(Color(0xFFEFEAF8), Color(0xFF4F3A8C)),
        CategoryColor.Research to TintPair(Color(0xFFF1F3F6), Color(0xFF3C4350)),
        CategoryColor.Teal to TintPair(Color(0xFFE3F3F3), Color(0xFF0F5C5C)),
        CategoryColor.Rose to TintPair(Color(0xFFFBE9EE), Color(0xFF8C2A4A)),
        // Slate is named in DS-2 without values; proposal: the neutral pair, pending design confirmation.
        CategoryColor.Slate to TintPair(Color(0xFFF1F3F6), Color(0xFF3C4350)),
    ),
)

/**
 * Dark theme (HO-3 "dark"). Tint pairs and category colours aren't given in the token JSON — DS-5
 * says "category tints are remapped to 20 % lightness variants"; these are proposals derived from
 * the dark surfaces and must be confirmed against the design (tracked in BUILD_STATUS).
 */
val DarkColors = LightColors.copy(
    brandPrimary = Color(0xFF7B96F0),
    brandPressed = Color(0xFFA3B6F5),
    brandTint = Color(0xFF1C2540),
    brandTintBorder = Color(0xFF2E3C66),
    bgCanvas = Color(0xFF0F1217),
    bgSurface = Color(0xFF171B22),
    bgSubtle = Color(0xFF1F242D),
    borderDefault = Color(0xFF2B313B),
    borderFocus = Color(0xFF7B96F0),
    textPrimary = Color(0xFFEDEFF3),
    textBody = Color(0xFFC7CCD6),
    textSecondary = Color(0xFFA3AAB8),
    textOnBrand = Color(0xFF0F1217),
    statusSuccess = Color(0xFF3FC48F),
    statusWarning = Color(0xFFE0A33C),
    statusError = Color(0xFFF08289),
    statusInfo = Color(0xFF7FB0EE),
    successTint = TintPair(Color(0xFF14291F), Color(0xFF3FC48F)),
    warningTint = TintPair(Color(0xFF2E2210), Color(0xFFE0A33C)),
    errorTint = TintPair(Color(0xFF2E1517), Color(0xFFF08289)),
    infoTint = TintPair(Color(0xFF14223A), Color(0xFF7FB0EE)),
    highlightPassage = Color(0xFF4A3F12),
    highlightPassageActive = Color(0xFF7A6418),
    category = mapOf(
        CategoryColor.Work to TintPair(Color(0xFF1C2540), Color(0xFFA3B6F5)),
        CategoryColor.Finance to TintPair(Color(0xFF14291F), Color(0xFF7FD6AE)),
        CategoryColor.Personal to TintPair(Color(0xFF2E2210), Color(0xFFE8BD70)),
        CategoryColor.Manuals to TintPair(Color(0xFF231C36), Color(0xFFBBA8EE)),
        CategoryColor.Research to TintPair(Color(0xFF1F242D), Color(0xFFC7CCD6)),
        CategoryColor.Teal to TintPair(Color(0xFF102828), Color(0xFF78CFCF)),
        CategoryColor.Rose to TintPair(Color(0xFF2E1520), Color(0xFFEFA0BC)),
        CategoryColor.Slate to TintPair(Color(0xFF1F242D), Color(0xFFC7CCD6)),
    ),
)

/** Type scale [size, line height, weight] from HO-3. Family = platform system font (SF Pro / Roboto). */
data class DvTypography(
    val display: TextStyle = style(28, 34, FontWeight.Bold),
    val title1: TextStyle = style(22, 28, FontWeight.Bold),
    val section: TextStyle = style(17, 22, FontWeight.SemiBold),
    val cardTitle: TextStyle = style(16, 21, FontWeight.SemiBold),
    val body: TextStyle = style(16, 23, FontWeight.Normal),
    val bodySmall: TextStyle = style(14, 20, FontWeight.Normal),
    val meta: TextStyle = style(13, 18, FontWeight.Normal),
    val label: TextStyle = style(12, 16, FontWeight.SemiBold),
    val tab: TextStyle = style(11, 14, FontWeight.Medium),
)

private fun style(size: Int, line: Int, weight: FontWeight) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

/** Counts, sizes, pages and dates use tabular numerals (DS-2). */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

object DvSpace {
    val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp
    val s5 = 20.dp; val s6 = 24.dp; val s7 = 32.dp; val s8 = 40.dp
    val pageInset = 20.dp
    val stackGap = 12.dp
}

object DvRadius {
    val sm = 6.dp; val md = 12.dp; val lg = 16.dp; val sheet = 20.dp; val pill = 999.dp
}

object DvSize {
    val control = 48.dp; val controlSmall = 40.dp; val chip = 36.dp; val tag = 24.dp; val cite = 24.dp
    val touchMin = 44.dp; val fab = 56.dp; val nav = 84.dp; val icon = 20.dp; val iconNav = 24.dp
    val thumbWidth = 44.dp; val thumbHeight = 56.dp
}

/** Motion durations (ms). Reduced motion makes all of them instant (DSN-6). */
object DvMotion {
    const val STATE_CHANGE = 200
    const val PROGRESS = 300
    const val SHEET = 250
    const val SCRIM = 150
}
