package app.docvault

import app.docvault.data.ask.AskEvent
import app.docvault.data.ask.AskSuggestionsDto
import app.docvault.data.ask.ConversationDetailDto
import app.docvault.data.ask.ConversationDto
import app.docvault.data.ask.ConversationListDto
import app.docvault.data.auth.MeDto
import app.docvault.data.auth.SessionDto
import app.docvault.data.documents.CompleteUploadResponseDto
import app.docvault.data.documents.DocumentDetailDto
import app.docvault.data.documents.InitiateUploadResponseDto
import app.docvault.data.documents.SemanticResponseDto
import app.docvault.data.documents.SyncResponseDto
import app.docvault.data.documents.UploadStatusDto
import app.docvault.data.remote.ApiJson
import app.docvault.data.privacy.CreatedShareLinkDto
import app.docvault.data.privacy.DeletionReceiptDto
import app.docvault.data.privacy.ExportDto
import app.docvault.data.privacy.ExportListDto
import app.docvault.data.privacy.ReauthTokenDto
import app.docvault.data.privacy.ShareLinkListDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Contract test (api-contract.md §3): the app's DTOs decode the shared example payloads, which CI
 * validates against the server-generated openapi.json. The files are vendored from the backend
 * repo into `contracts/` (see contracts/README.md). Decoded strictly (unknown keys rejected) so a
 * field the server added but the app doesn't model is noticed here, while production decoding stays
 * lenient (ApiJson) for forward compatibility.
 */
class ContractFixturesTest {
    private val dir = File(System.getProperty("user.dir"), "../contracts/fixtures/api").canonicalFile
    private val strict = Json { ignoreUnknownKeys = false; explicitNulls = false }
    private fun read(name: String) = File(dir, name).readText()

    @Test fun sessionDecodes() {
        val s = strict.decodeFromString<SessionDto>(read("session.json"))
        assertEquals("bawo@example.com", s.user.email)
        assertTrue(s.isNewUser)
    }

    @Test fun meDecodesWithNotificationSettings() {
        val me = strict.decodeFromString<MeDto>(read("me.json"))
        assertEquals(true, me.settings.notifications.documentReady)
        assertEquals(listOf("email"), me.signInMethods)
        assertEquals(null, me.displayName)
    }

    @Test fun researchPayloadsDecode() {
        val done = strict.decodeFromString<app.docvault.data.research.ResearchDto>(read("research-complete.json"))
        assertEquals(3, done.report!!.sections.size)
        assertEquals("not_found", done.report!!.sections[2].status)
        assertEquals(2, done.report!!.sources.single().passages)
        val running = strict.decodeFromString<app.docvault.data.research.ResearchDto>(read("research-running.json"))
        assertTrue(running.active && running.report == null && running.background)
        assertEquals(2, strict.decodeFromString<app.docvault.data.research.ResearchListDto>(read("research-list.json")).items.size)
        strict.decodeFromString<app.docvault.data.research.NoteDto>(read("note.json"))
        assertEquals(1, strict.decodeFromString<app.docvault.data.research.NoteListDto>(read("notes.json")).items.size)
        val similar = strict.decodeFromString<app.docvault.data.research.SimilarListDto>(read("similar.json"))
        assertEquals("ok", similar.status)
    }

    @Test fun stage9AuthPayloadsDecode() {
        assertEquals(listOf("email", "passkey", "google"), strict.decodeFromString<app.docvault.data.auth.AuthProvidersDto>(read("auth-providers.json")).methods)
        val keys = strict.decodeFromString<app.docvault.data.auth.PasskeyListDto>(read("passkeys.json")).items
        assertEquals(listOf("Pixel 8", null), keys.map { it.label })
    }

    @Test fun privacyPayloadsDecode() {
        val created = strict.decodeFromString<CreatedShareLinkDto>(read("share-link-created.json"))
        assertTrue(created.url.contains("/s/"))
        val links = strict.decodeFromString<ShareLinkListDto>(read("share-links.json")).items
        assertEquals(listOf(true, false), links.map { it.active })
        val ready = strict.decodeFromString<ExportDto>(read("export.json"))
        assertEquals("ready", ready.status)
        assertTrue(ready.downloadUrl != null && !ready.active)
        val list = strict.decodeFromString<ExportListDto>(read("exports.json")).items
        assertEquals(listOf("running", "failed"), list.map { it.status })
        assertEquals("EXPORT_FAILED", list[1].errorCode)
        strict.decodeFromString<ReauthTokenDto>(read("reauth-token.json"))
        assertEquals("DV-7F3K-2026", strict.decodeFromString<DeletionReceiptDto>(read("deletion-receipt.json")).reference)
    }

    @Test fun errorEnvelopesExposeCodeAndDetails() {
        for (name in listOf("error-code-invalid.json", "error-rate-limited.json", "error-validation.json")) {
            val error = ApiJson.parseToJsonElement(read(name)).jsonObject.getValue("error").jsonObject
            assertTrue(error.getValue("code").jsonPrimitive.content.matches(Regex("^[A-Z][A-Z0-9_]+$")), name)
        }
    }

    @Test fun askConversationsDecode() {
        strict.decodeFromString<ConversationDto>(read("conversation.json"))
        assertEquals(1, strict.decodeFromString<ConversationListDto>(read("conversations.json")).items.size)
        val detail = strict.decodeFromString<ConversationDetailDto>(read("conversation-detail.json"))
        val answer = detail.messages[1]
        assertEquals(listOf("text", "cite", "text", "cite", "gap"), answer.segments.map { it.type })
        assertTrue(answer.citations[1].deleted)
        assertEquals(null, answer.citations[1].documentTitle)
        assertEquals("not_found", detail.messages[3].status)
        assertEquals(1, strict.decodeFromString<AskSuggestionsDto>(read("ask-suggestions.json")).questions.size)
    }

    @Test fun everyValidAskStreamExampleDecodes() {
        val events = Json(strict) { classDiscriminator = "type" }
        val examples = ApiJson.parseToJsonElement(File(dir, "../examples.json").readText()).jsonObject.getValue("cases").jsonArray
        val ask = examples.map { it.jsonObject }.single { it.getValue("schema").jsonPrimitive.content == "ask-stream.schema.json" }
        val decoded = ask.getValue("valid").jsonArray.map { events.decodeFromJsonElement(AskEvent.serializer(), it) }
        assertTrue(decoded.isNotEmpty())
        assertTrue(decoded.any { it is AskEvent.Cite } && decoded.any { it is AskEvent.End })
    }

    @Test fun semanticSearchDecodesRelatedRows() {
        val res = strict.decodeFromString<SemanticResponseDto>(read("search-semantic.json"))
        assertEquals(false, res.degraded)
        assertEquals("cancellation", res.items.single().relatedLabel)
        assertEquals(listOf("7 Cancellation"), res.items.single().match?.headingPath)
    }

    @Test fun syncPageDecodesEveryDocumentField() {
        val page = strict.decodeFromString<SyncResponseDto>(read("sync.json"))
        assertEquals(listOf("ready", "failed"), page.documents.map { it.status })
        assertEquals("PDF_ENCRYPTED", page.documents[1].failure?.code)
        assertEquals("document", page.tombstones.single().entity)
        assertEquals("Finance", page.categories.single().name)
    }

    @Test fun uploadPayloadsDecode() {
        val up = strict.decodeFromString<InitiateUploadResponseDto>(read("upload-initiate.json"))
        assertEquals(listOf(1, 2), up.parts.map { it.partNumber })
        val dup = strict.decodeFromString<InitiateUploadResponseDto>(read("upload-duplicate.json"))
        assertEquals("duplicate", dup.status)
        assertEquals(listOf(1), strict.decodeFromString<UploadStatusDto>(read("upload-status.json")).completedParts)
        assertEquals("processing", strict.decodeFromString<CompleteUploadResponseDto>(read("upload-complete.json")).document.status)
    }

    @Test fun documentDetailDecodesTheFieldsTheSheetUses() {
        // The detail sheet models only status + processing history; the rest arrives via sync.
        val d = ApiJson.decodeFromString<DocumentDetailDto>(read("document-detail.json"))
        assertEquals("PDF_ENCRYPTED", d.processing.single().errorCode)
    }

    @Test fun everyFixtureIsListedInTheIndex() {
        val indexed = ApiJson.parseToJsonElement(read("index.json")).jsonObject.keys.filterNot { it.startsWith("_") }.toSet()
        val files = dir.list()!!.filter { it.endsWith(".json") && it != "index.json" }.toSet()
        assertEquals(files, indexed)
    }
}
