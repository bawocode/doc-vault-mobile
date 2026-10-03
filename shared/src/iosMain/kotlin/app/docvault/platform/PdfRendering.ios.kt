@file:OptIn(ExperimentalForeignApi::class)

package app.docvault.platform

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIImagePNGRepresentation
import platform.zlib.Z_FINISH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream
import platform.zlib.ZLIB_VERSION
import platform.zlib.Bytef

actual class PdfDocumentRenderer actual constructor(path: String) {
    private val doc = PDFDocument(NSURL.fileURLWithPath(path))

    actual val pageCount: Int get() = doc?.pageCount?.toInt() ?: 0

    actual suspend fun render(index: Int, widthPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val page = doc?.pageAtIndex(index.toULong()) ?: return@withContext null
        // boundsForBox is unrotated; thumbnailOfSize draws in display orientation (handles /Rotate).
        val (bw, bh) = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents { size.width to size.height }
        val turned = (page.rotation / 90) % 2 != 0L
        val (pw, ph) = if (turned) bh to bw else bw to bh
        val w = widthPx.toDouble()
        val h = (w * ph / pw).coerceAtLeast(1.0)
        // thumbnailOfSize works in points; scale 1 image, so points = pixels here.
        val image = page.thumbnailOfSize(CGSizeMake(w, h), kPDFDisplayBoxMediaBox)
        UIImagePNGRepresentation(image)?.toByteArray()?.let(::decodeImage)
    }

    actual fun close() = Unit
}

actual fun gunzip(bytes: ByteArray): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    val chunk = 64 * 1024
    val out = allocArray<UByteVar>(chunk)
    val result = mutableListOf<ByteArray>()
    bytes.usePinned { pinned ->
        stream.next_in = pinned.addressOf(0).reinterpret<Bytef>()
        stream.avail_in = bytes.size.toUInt()
        check(inflateInit2(stream.ptr, 16 + 15, ZLIB_VERSION, sizeOf()) == Z_OK) { "inflateInit2 failed" }
        try {
            while (true) {
                stream.next_out = out.reinterpret()
                stream.avail_out = chunk.toUInt()
                val rc = inflate(stream.ptr, Z_FINISH)
                val produced = chunk - stream.avail_out.toInt()
                if (produced > 0) result += out.readBytes(produced)
                if (rc == Z_STREAM_END) break
                check(rc == Z_OK || rc == platform.zlib.Z_BUF_ERROR) { "inflate failed: $rc" }
                if (stream.avail_in == 0u && produced == 0) break
            }
        } finally {
            inflateEnd(stream.ptr)
        }
    }
    val total = result.sumOf { it.size }
    ByteArray(total).also { dst -> var o = 0; result.forEach { it.copyInto(dst, o); o += it.size } }
}

private fun sizeOf(): Int = kotlinx.cinterop.sizeOf<z_stream>().toInt()
