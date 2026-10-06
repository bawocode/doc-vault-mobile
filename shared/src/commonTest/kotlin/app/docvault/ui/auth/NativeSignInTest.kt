package app.docvault.ui.auth

import app.docvault.data.auth.AuthState
import app.docvault.platform.NativeResult
import app.docvault.testing.AuthHarness
import app.docvault.testing.FakeApi
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NativeSignInTest {
    private val dispatcher = StandardTestDispatcher()
    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun harness(methods: String = """["email","passkey","google"]""") = AuthHarness().apply {
        api.routes["GET /v1/auth/providers"] = { respond("""{"methods":$methods}""", HttpStatusCode.OK, FakeApi.JSON) }
        api.routes["GET /v1/me"] = { respond(FakeApi.ME, HttpStatusCode.OK, FakeApi.JSON) }
    }

    @Test fun showsWhatTheServerOffersAndFallsBackToEmailWhenUnreachable() = runTest(dispatcher) {
        val vm = OnboardingViewModel(harness().repository)
        assertEquals(listOf("email", "passkey", "google"), vm.state.first { it.methods.size > 1 }.methods)
        val offline = AuthHarness() // no providers route → 404 → email only
        assertEquals(listOf("email"), OnboardingViewModel(offline.repository).state.value.methods)
    }

    @Test fun googleSendsTheSameNonceItGaveThePhoneAndSignsIn() = runTest(dispatcher) {
        val h = harness()
        var bodySeen = ""
        h.api.routes["POST /v1/auth/google"] = { req ->
            bodySeen = h.api.bodyOf(req)
            respond(FakeApi.session("a1", "r1", isNew = true), HttpStatusCode.OK, FakeApi.JSON)
        }
        val vm = OnboardingViewModel(h.repository)
        var nonceGiven = ""
        vm.google { nonce -> nonceGiven = nonce; NativeResult.Ok("google-id-token") }
        h.repository.state.first { it is AuthState.SignedIn }
        assertTrue(nonceGiven.length >= 40)
        assertTrue(bodySeen.contains("\"idToken\":\"google-id-token\"") && bodySeen.contains("\"nonce\":\"$nonceGiven\""))
    }

    @Test fun cancellingTheSheetDoesNothingAndNoAccountIsExplained() = runTest(dispatcher) {
        val h = harness()
        val vm = OnboardingViewModel(h.repository)
        vm.google { NativeResult.Cancelled }
        vm.state.first { it.busy == null }
        assertEquals(0, h.api.count("POST /v1/auth/google"))
        vm.google { NativeResult.Unavailable("NoCredentialException") }
        assertEquals(NativeCopy.GOOGLE_UNAVAILABLE, vm.state.first { it.error != null }.error)
    }

    @Test fun passkeyAnswersTheServersChallenge() = runTest(dispatcher) {
        val h = harness()
        h.api.routes["POST /v1/auth/passkey/login/options"] = {
            respond("""{"challengeId":"c-1","options":{"challenge":"abc","rpId":"docvault.app"}}""", HttpStatusCode.OK, FakeApi.JSON)
        }
        var verifyBody = ""
        h.api.routes["POST /v1/auth/passkey/login/verify"] = { req ->
            verifyBody = h.api.bodyOf(req)
            respond(FakeApi.session("a1", "r1"), HttpStatusCode.OK, FakeApi.JSON)
        }
        val vm = OnboardingViewModel(h.repository)
        var optionsGiven = ""
        vm.passkey { json -> optionsGiven = json; NativeResult.Ok("""{"id":"cred","rawId":"cred","type":"public-key","response":{}}""") }
        assertIs<AuthState.SignedIn>(h.repository.state.first { it is AuthState.SignedIn })
        assertTrue(optionsGiven.contains("\"challenge\":\"abc\""))
        assertTrue(verifyBody.startsWith("""{"challengeId":"c-1","response":{"id":"cred""""))
    }
}
