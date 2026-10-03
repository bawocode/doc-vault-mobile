package app.docvault.viewer

import app.docvault.data.remote.ApiJson
import app.docvault.data.viewer.HighlightResolver
import app.docvault.data.viewer.Layout
import app.docvault.data.viewer.NormRect
import kotlinx.serialization.Serializable
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * VIEW-1/3: highlight rects cover the passage on real layout artefacts — single column, two columns,
 * rotated page, OCR page, DOCX rendition. Fixtures and their independently derived expected boxes come
 * from doc-vault-backend (apps/worker/scripts/make_layout_fixtures.py), vendored into contracts/.
 */
class HighlightGeometryTest {
    @Serializable
    private data class Case(val page: Int, val phrase: String, val charRange: List<Int>, val expected: List<List<Float>>, val oracle: String)

    @Serializable
    private data class Fixture(val layout: Layout, val cases: List<Case>)

    private val dir = File(System.getProperty("user.dir"), "../contracts/fixtures/layout").canonicalFile

    @Test fun everyFixtureCaseReachesIoU08() {
        val files = dir.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }
        assertEquals(
            setOf("docx-rendition", "ocr", "rotated", "single-column", "two-column"),
            files.map { it.nameWithoutExtension }.toSet(),
        )
        val report = mutableListOf<String>()
        for (file in files) {
            val fixture = ApiJson.decodeFromString(Fixture.serializer(), file.readText())
            for (c in fixture.cases) {
                val page = fixture.layout.page(c.page)!!
                assertEquals(c.phrase, page.text.substring(c.charRange[0], c.charRange[1]), "${file.name}: range points at the phrase")
                val got = HighlightResolver.resolve(page, c.charRange[0], c.charRange[1])
                assertEquals(c.expected.size, got.size, "${file.name} '${c.phrase}': one rect per line")
                for (e in c.expected) {
                    val expected = NormRect(e[0], e[1], e[2], e[3])
                    val best = got.maxOf { it.iou(expected) }
                    report += "${file.nameWithoutExtension} '${c.phrase.replace("\r\n", " ")}' (${c.oracle}): IoU ${"%.3f".format(best)}"
                    assertTrue(best >= 0.8f, "${file.name} '${c.phrase}': IoU $best < 0.8 (got $got, expected $expected)")
                }
            }
        }
        println(report.joinToString("\n"))
    }

    @Test fun aRangeWithNoWordsHasNoRects() {
        val fixture = ApiJson.decodeFromString(Fixture.serializer(), File(dir, "single-column.json").readText())
        val page = fixture.layout.pages.first()
        assertTrue(HighlightResolver.resolve(page, 5, 5).isEmpty())
        assertTrue(HighlightResolver.resolve(page, page.text.length + 10, page.text.length + 20).isEmpty())
    }
}
