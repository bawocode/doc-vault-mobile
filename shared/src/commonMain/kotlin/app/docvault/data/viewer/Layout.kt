package app.docvault.data.viewer

import app.docvault.data.remote.ApiJson
import kotlinx.serialization.Serializable

/**
 * Layout artefact v1 (ADR-0003), written by the read stage. Coordinates are normalised 0–1 in the
 * displayed (rotated) page, top-left origin. `text` is exactly the server's page text, so search and
 * citation char ranges index into it directly.
 */
@Serializable
data class Layout(val v: Int, val pages: List<LayoutPage>) {
    fun page(n: Int): LayoutPage? = pages.firstOrNull { it.n == n }

    companion object {
        fun parse(json: String): Layout = ApiJson.decodeFromString(serializer(), json)
    }
}

@Serializable
data class LayoutPage(
    val n: Int,
    val w: Double,
    val h: Double,
    val rot: Int = 0,
    val ocr: Boolean = false,
    val text: String,
    /** `[charStart, charEnd, x0, y0, x1, y1]` per word. */
    val words: List<List<Double>> = emptyList(),
) {
    val aspect: Double get() = if (h > 0) w / h else 0.707
}

/** A highlight rectangle, normalised to the page (0–1, top-left origin). */
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun union(o: NormRect) = NormRect(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))

    fun iou(o: NormRect): Float {
        val ix = (minOf(right, o.right) - maxOf(left, o.left)).coerceAtLeast(0f)
        val iy = (minOf(bottom, o.bottom) - maxOf(top, o.top)).coerceAtLeast(0f)
        val inter = ix * iy
        val union = width * height + o.width * o.height - inter
        return if (union > 0f) inter / union else 0f
    }
}
