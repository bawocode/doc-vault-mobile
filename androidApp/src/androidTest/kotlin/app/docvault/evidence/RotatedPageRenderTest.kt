package app.docvault.evidence

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.docvault.platform.PdfDocumentRenderer
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * VIEW-1/3 on device: the layout artefact's boxes are in the *displayed* orientation, so the renderer
 * must honour /Rotate or highlights land on a sideways page. A 400×200 pt page with /Rotate 90 must
 * render portrait (200 wide × 400 tall).
 */
@RunWith(AndroidJUnit4::class)
class RotatedPageRenderTest {
    @Test
    fun rotatedPagesRenderInDisplayOrientation() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.cacheDir, "rotated.pdf").apply { writeBytes(rotatedPdf()) }
        val renderer = PdfDocumentRenderer(file.absolutePath)
        try {
            val bitmap = assertNotNull(renderer.render(0, 400))
            assertTrue(bitmap.height > bitmap.width, "rendered ${bitmap.width}×${bitmap.height}: /Rotate ignored")
        } finally {
            renderer.close()
        }
    }

    /** Minimal valid PDF: one 400×200 page, /Rotate 90, with a correct xref table. */
    private fun rotatedPdf(): ByteArray {
        val objects = listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 200] /Rotate 90 /Contents 4 0 R >>",
            "<< /Length 44 >>\nstream\n0 0 1 rg 10 10 100 50 re f 0 0 0 rg 1 w\nendstream",
        )
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = mutableListOf<Int>()
        objects.forEachIndexed { i, body ->
            offsets += out.length
            out.append("${i + 1} 0 obj\n$body\nendobj\n")
        }
        val xref = out.length
        out.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { out.append("%010d 00000 n \n".format(it)) }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return out.toString().toByteArray(Charsets.ISO_8859_1)
    }
}
