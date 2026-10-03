package app.docvault.platform

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Renders pages of a local PDF to bitmaps (ADR-0003): Android `PdfRenderer`, iOS CoreGraphics.
 * Bitmaps are in the page's displayed orientation, so highlight coordinates from the layout artefact
 * (also display-space) line up. One instance per open document; callers close it.
 */
expect class PdfDocumentRenderer(path: String) {
    val pageCount: Int

    /** Page [index] (0-based) at [widthPx] wide, or null if PDFium/CoreGraphics can't render it. */
    suspend fun render(index: Int, widthPx: Int): ImageBitmap?

    fun close()
}

/** Inflates gzip data (the layout artefact, if the transport didn't already). */
expect fun gunzip(bytes: ByteArray): ByteArray

fun ByteArray.isGzip(): Boolean = size > 2 && this[0] == 0x1f.toByte() && this[1] == 0x8b.toByte()
