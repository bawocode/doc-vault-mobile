package app.docvault

import app.docvault.data.auth.MeDto
import app.docvault.data.auth.SessionDto
import app.docvault.data.remote.ApiJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Contract test (api-contract.md §3): the app's DTOs decode the shared example payloads, which CI
 * validates against the server-generated openapi.json. Decoded strictly (unknown keys rejected) so a
 * field the server added but the app doesn't model is noticed here, while production decoding stays
 * lenient (ApiJson) for forward compatibility.
 */
class ContractFixturesTest {
    private val dir = File(System.getProperty("user.dir"), "../../../packages/contracts/fixtures/api").canonicalFile
    private val strict = Json { ignoreUnknownKeys = false; explicitNulls = false }
    private fun read(name: String) = File(dir, name).readText()

    @Test fun sessionDecodes() {
        val s = strict.decodeFromString<SessionDto>(read("session.json"))
        assertEquals("bawo@example.com", s.user.email)
        assertTrue(s.isNewUser)
    }

    @Test fun meDecodesIgnoringSettingsTheAppDoesNotModelYet() {
        // `settings` is server-side preference state the app doesn't render until Stage 8.
        val raw = ApiJson.parseToJsonElement(read("me.json")).jsonObject
        val me = strict.decodeFromJsonElement(MeDto.serializer(), JsonObject(raw - "settings"))
        assertEquals(listOf("email"), me.signInMethods)
        assertEquals(null, me.displayName)
    }

    @Test fun errorEnvelopesExposeCodeAndDetails() {
        for (name in listOf("error-code-invalid.json", "error-rate-limited.json", "error-validation.json")) {
            val error = ApiJson.parseToJsonElement(read(name)).jsonObject.getValue("error").jsonObject
            assertTrue(error.getValue("code").jsonPrimitive.content.matches(Regex("^[A-Z][A-Z0-9_]+$")), name)
        }
    }

    @Test fun everyFixtureIsListedInTheIndex() {
        val indexed = ApiJson.parseToJsonElement(read("index.json")).jsonObject.keys.filterNot { it.startsWith("_") }.toSet()
        val files = dir.list()!!.filter { it.endsWith(".json") && it != "index.json" }.toSet()
        assertEquals(files, indexed)
    }
}
