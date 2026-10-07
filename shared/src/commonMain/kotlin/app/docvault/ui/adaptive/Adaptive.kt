package app.docvault.ui.adaptive

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity

/** Material 3 width classes: phones (compact), small tablets and unfolded foldables (medium), tablets (expanded). */
enum class WidthClass { Compact, Medium, Expanded }

/** A fold the layout must respect: where it is (dp from the window's left/top) and which way it runs. */
data class Fold(val vertical: Boolean, val startDp: Float, val endDp: Float, val separating: Boolean)

/** The window as the screens need it (size class, fold posture); built from material3-adaptive. */
data class AdaptiveInfo(
    val widthDp: Float,
    val heightDp: Float,
    val fold: Fold? = null,
    /** Half-open with a horizontal fold, like a laptop (tabletop). */
    val tabletop: Boolean = false,
) {
    val width: WidthClass get() = widthClassOf(widthDp)
    val compact: Boolean get() = width == WidthClass.Compact
    /** Book posture: a vertical fold that splits the screen in two. */
    val book: Boolean get() = fold?.let { it.vertical && it.separating } == true

    companion object {
        fun widthClassOf(widthDp: Float) = when {
            widthDp < 600f -> WidthClass.Compact
            widthDp < 840f -> WidthClass.Medium
            else -> WidthClass.Expanded
        }
    }
}

@Composable
fun rememberAdaptiveInfo(): AdaptiveInfo {
    val density = LocalDensity.current
    val size = currentWindowSize()
    val info = currentWindowAdaptiveInfo()
    val hinge = info.windowPosture.hingeList.firstOrNull { it.isSeparating || !it.isFlat }
    val fold = hinge?.let { h ->
        with(density) {
            if (h.isVertical) Fold(true, h.bounds.left.toDp().value, h.bounds.right.toDp().value, h.isSeparating)
            else Fold(false, h.bounds.top.toDp().value, h.bounds.bottom.toDp().value, h.isSeparating)
        }
    }
    return with(density) {
        AdaptiveInfo(size.width.toDp().value, size.height.toDp().value, fold, info.windowPosture.isTabletop)
    }
}

/** Document cards reflow into columns at least this wide: 1 on phones, 2–3 on tablets. */
val CARD_MIN_WIDTH = 340.dp

/** Longest comfortable line for reading and forms (about 70–80 characters). */
val READABLE_MAX_WIDTH = 720.dp

/**
 * Centres text-first screens (Ask, Profile, settings, sign-in) at a readable width on large screens,
 * instead of stretching lines across a tablet. No effect on phones.
 */
@Composable
fun ReadableWidth(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = READABLE_MAX_WIDTH).fillMaxSize()) { content() }
    }
}
