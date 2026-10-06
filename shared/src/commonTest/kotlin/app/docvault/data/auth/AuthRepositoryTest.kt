package app.docvault.data.auth

import app.docvault.testing.AuthHarness
import app.docvault.testing.FakeApi
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthRepositoryTest {
    @Test fun verifyCodeStoresTheSessionAndCachesTheAccount() = runTest {
        val h = AuthHarness()
        h.api.routes["POST /v1/auth/email/verify"] = { respond(FakeApi.session("a1", "r1", isNew = true), HttpStatusCode.OK, FakeApi.JSON) }
        h.api.routes["GET /v1/me"] = { req ->
            assertEquals("Bearer a1", req.headers[HttpHeaders.Authorization])
            respond(FakeApi.ME, HttpStatusCode.OK, FakeApi.JSON)
        }

        h.repository.verifyCode(" bawo@example.com ", "123456")

        assertEquals(AuthState.SignedIn("u-1", "bawo@example.com"), h.repository.state.value)
        assertEquals("r1", h.sessions.load()?.refreshToken)
        assertEquals("bawo@example.com", h.local.account?.email)
        val body = h.api.bodyOf(h.api.requests.first())
        assertTrue(body.contains(""""email":"bawo@example.com""""), body)
        assertTrue(body.contains(""""device":{"id":"${h.sessions.installId()}""""), "stable install id is sent: $body")
        // Public auth endpoints never carry a bearer token.
        assertNull(h.api.requests.first().headers[HttpHeaders.Authorization])
    }

    @Test fun parallel401sTriggerExactlyOneRefreshThenRetryWithTheNewToken() = runTest {
        val h = AuthHarness()
        h.sessions.save(StoredSession("expired", "r1", "u-1", "bawo@example.com"))
        h.api.routes["GET /v1/me"] = { req ->
            if (req.headers[HttpHeaders.Authorization] == "Bearer a2") respond(FakeApi.ME, HttpStatusCode.OK, FakeApi.JSON)
            else respond(FakeApi.error("TOKEN_EXPIRED"), HttpStatusCode.Unauthorized, FakeApi.JSON)
        }
        h.api.routes["POST /v1/auth/refresh"] = { req ->
            assertTrue(h.api.bodyOf(req).contains(""""refreshToken":"r1""""))
            delay(50) // widen the window so a second refresh would be visible
            respond(FakeApi.session("a2", "r2"), HttpStatusCode.OK, FakeApi.JSON)
        }

        val results = List(3) { async { h.authApi.me() } }.awaitAll()

        assertEquals(3, results.size)
        assertEquals(1, h.api.count("POST /v1/auth/refresh"), "single-flight refresh")
        assertEquals("r2", h.sessions.load()?.refreshToken, "rotated tokens persisted")
        assertEquals("a2", h.sessions.load()?.accessToken)
    }

    /**
     * Found on the emulator (Stage 10): a slow request sent with the old access token got its 401
     * after another request had already refreshed. Refreshing again with the stale refresh token is
     * reuse to the server, which revoked the session and signed the user out.
     */
    @Test fun aLate401AfterARefreshUsesTheNewTokensInsteadOfRefreshingAgain() = runTest {
        val h = AuthHarness()
        h.sessions.save(StoredSession("a1", "r1", "u-1", "bawo@example.com"))
        val used = mutableListOf<String>()
        h.api.routes["GET /v1/me"] = { req ->
            if (req.headers[HttpHeaders.Authorization] == "Bearer a2") respond(FakeApi.ME, HttpStatusCode.OK, FakeApi.JSON)
            else respond(FakeApi.error("TOKEN_EXPIRED"), HttpStatusCode.Unauthorized, FakeApi.JSON)
        }
        h.api.routes["GET /v1/slow"] = { req ->
            // Answers 401 for the old token well after the refresh has finished.
            if (req.headers[HttpHeaders.Authorization] == "Bearer a2") respond("{}", HttpStatusCode.OK, FakeApi.JSON)
            else {
                delay(300)
                respond(FakeApi.error("TOKEN_EXPIRED"), HttpStatusCode.Unauthorized, FakeApi.JSON)
            }
        }
        h.api.routes["POST /v1/auth/refresh"] = { req ->
            val body = h.api.bodyOf(req)
            val token = body.substringAfter("\"refreshToken\":\"").substringBefore('"')
            used += token
            if (token == "r1" && used.size == 1) respond(FakeApi.session("a2", "r2"), HttpStatusCode.OK, FakeApi.JSON)
            else respond(FakeApi.error("REFRESH_REUSED"), HttpStatusCode.Unauthorized, FakeApi.JSON)
        }

        val slow = async { h.client.get("v1/slow") }
        delay(50)
        h.authApi.me() // 401 → refresh r1 → a2/r2
        val late = slow.await()

        assertEquals(HttpStatusCode.OK, late.status, "the late request retried with the new token")
        assertEquals(listOf("r1"), used, "never refreshed with the stale token")
        assertEquals("r2", h.sessions.load()?.refreshToken)
        assertEquals(0, h.local.wipes)
    }

    @Test fun aRejectedRefreshEndsTheSessionAndWipesLocalData() = runTest {
        val h = AuthHarness()
        h.sessions.save(StoredSession("expired", "stolen", "u-1", "bawo@example.com"))
        h.api.routes["GET /v1/me"] = { respond(FakeApi.error("TOKEN_EXPIRED"), HttpStatusCode.Unauthorized, FakeApi.JSON) }
        h.api.routes["POST /v1/auth/refresh"] = { respond(FakeApi.error("REFRESH_REUSED"), HttpStatusCode.Unauthorized, FakeApi.JSON) }

        runCatching { h.authApi.me() }

        assertIs<AuthState.SignedOut>(h.repository.state.value)
        assertNull(h.sessions.load())
        assertEquals(1, h.local.wipes)
    }

    @Test fun signOutWipesEverythingEvenWhenOffline() = runTest {
        val h = AuthHarness()
        h.sessions.save(StoredSession("a1", "r1", "u-1", "bawo@example.com"))
        val installId = h.sessions.installId()
        h.api.routes["POST /v1/auth/logout"] = { error("offline") }

        h.repository.signOut()

        assertIs<AuthState.SignedOut>(h.repository.state.value)
        assertNull(h.sessions.load())
        assertEquals(1, h.local.wipes)
        assertTrue(h.sessions.installId() != installId, "install id is wiped too")
    }

    @Test fun signOutTellsTheServerWhichSessionToRevoke() = runTest {
        val h = AuthHarness()
        h.sessions.save(StoredSession("a1", "r1", "u-1", "bawo@example.com"))
        h.api.routes["POST /v1/auth/logout"] = { req ->
            assertEquals("Bearer a1", req.headers[HttpHeaders.Authorization])
            assertTrue(h.api.bodyOf(req).contains(""""refreshToken":"r1""""))
            respond("", HttpStatusCode.NoContent)
        }
        h.repository.signOut()
        assertEquals(1, h.api.count("POST /v1/auth/logout"))
    }
}
