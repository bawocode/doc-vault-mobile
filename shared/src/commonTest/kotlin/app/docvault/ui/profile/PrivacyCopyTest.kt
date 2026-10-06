package app.docvault.ui.profile

import app.docvault.data.auth.MeDto
import app.docvault.data.privacy.ExportDto
import app.docvault.data.privacy.ExportProgressDto
import app.docvault.data.privacy.ShareLinkDto
import app.docvault.data.remote.ApiException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PrivacyCopyTest {
    private val me = MeDto("u", "bawo.nelson@example.com", null, "free", 1_200_000_000, null, 44, 2, listOf("email", "google"))
    private fun link(id: String, active: Boolean, expires: String) = ShareLinkDto(id, "d", "Lease", expires, active, 0, "2026-10-01T00:00:00Z")
    private fun export(status: String, phase: String, files: Pair<Int, Int>, bytes: Pair<Long, Long>) =
        ExportDto("e", status, ExportProgressDto(phase, files.first, files.second, bytes.first, bytes.second), null, null, null, null, "2026-10-06T00:00:00Z")

    @Test fun profileHeaderAndStorage() {
        assertEquals("BN", PrivacyCopy.initials(me))
        assertEquals("Email · Google", PrivacyCopy.signedInWith(me.signInMethods))
        assertEquals("1.2 GB used", PrivacyCopy.storage(me))
        assertEquals("1.2 GB used of 5.0 GB", PrivacyCopy.storage(me.copy(storageQuotaBytes = 5_000_000_000)))
        assertEquals("44 documents · 2 research notes", PrivacyCopy.counts(me))
        assertEquals("1 document", PrivacyCopy.counts(me.copy(documentCount = 1, researchNoteCount = 0)))
    }

    @Test fun offlineDocumentsLine() {
        assertEquals("Keep files opened in the last 30 days · 380.0 MB", PrivacyCopy.offline(3 to 380_000_000L))
        assertTrue(PrivacyCopy.offline(0 to 0L).endsWith("none on this phone"))
    }

    @Test fun sharedLinksSummaryNamesTheSoonestExpiry() {
        val date = { iso: String -> iso.substring(5, 10) }
        assertEquals("None active · links expire and can be revoked", PrivacyCopy.links(emptyList(), date))
        val links = listOf(link("a", true, "2026-10-13T00:00:00Z"), link("b", true, "2026-10-09T00:00:00Z"), link("c", false, "2026-10-01T00:00:00Z"))
        assertEquals("2 active · expires 10-09 · revoke any time", PrivacyCopy.links(links, date))
    }

    @Test fun exportProgressUsesBytesThenFiles() {
        assertEquals(38, PrivacyCopy.percent(export("running", "packaging", 17 to 44, 460_000_000L to 1_200_000_000L)))
        assertEquals(50, PrivacyCopy.percent(export("running", "collecting", 2 to 4, 0L to 0L)))
        assertEquals(100, PrivacyCopy.percent(export("ready", "done", 44 to 44, 1L to 1L)))
        assertEquals(
            "Original files · 17 of 44 · 460.0 MB of 1.2 GB",
            PrivacyCopy.exportProgress(export("running", "packaging", 17 to 44, 460_000_000L to 1_200_000_000L)),
        )
        assertEquals("Export stopped at 38 % · nothing was lost", PrivacyCopy.exportRow(export("failed", "packaging", 17 to 44, 460_000_000L to 1_200_000_000L)) { it })
    }

    @Test fun deletionCopyStatesTheBackupWindow() {
        assertTrue(PrivacyCopy.DELETE_RUNS.contains("within 30 days"))
        assertTrue(PrivacyCopy.closedBody(44).contains("44 documents") && PrivacyCopy.closedBody(44).contains("30 days"))
        assertTrue(PrivacyCopy.FACTS.last().second.contains("30 days"))
        assertTrue(PrivacyCopy.deleteItems(me).first().startsWith("44 documents (1.2 GB)"))
    }

    @Test fun errorsMapToAppCopy() {
        assertEquals("That code isn't right. Check the email and try again.", PrivacyCopy.error(ApiException.Http(400, "CODE_INVALID", "x", null)))
        assertTrue(PrivacyCopy.error(ApiException.Network(null)).startsWith("No connection"))
        assertEquals("Something went wrong. Try again.", PrivacyCopy.error(ApiException.Http(500, "INTERNAL", "x", null)))
    }
}
