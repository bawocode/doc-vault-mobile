package app.docvault.ui.auth

import app.docvault.data.auth.AuthState
import app.docvault.testing.AuthHarness
import app.docvault.testing.FakeApi
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelsTest {
    private val dispatcher = StandardTestDispatcher()
    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher) { block() }

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test fun emailIsValidatedOnBlurNotWhileTyping() = test {
        val vm = SignInViewModel(AuthHarness().repository)
        vm.onEmailChange("bawo@example")
        assertNull(vm.state.value.emailError, "no error while typing")
        vm.onEmailBlur()
        assertEquals(AuthCopy.EMAIL_INVALID, vm.state.value.emailError)
        vm.onEmailChange("bawo@example.com")
        assertNull(vm.state.value.emailError, "fixing the value clears the error")
    }

    @Test fun continueSendsTheCodeAndNavigates() = test {
        val h = AuthHarness()
        h.api.routes["POST /v1/auth/email/start"] = { respond("{}", HttpStatusCode.Accepted, FakeApi.JSON) }
        val vm = SignInViewModel(h.repository)
        vm.onEmailChange("bawo@example.com")
        vm.onContinue()
        assertTrue(vm.state.value.sending)
        assertEquals(SignInViewModel.Effect.CodeSent("bawo@example.com"), vm.effects.first())
        advanceUntilIdle()
        assertFalse(vm.state.value.sending)
    }

    @Test fun invalidEmailOnContinueFocusesTheFieldWithoutCallingTheServer() = test {
        val h = AuthHarness()
        val vm = SignInViewModel(h.repository)
        vm.onEmailChange("nope")
        vm.onContinue()
        assertEquals(SignInViewModel.Effect.FocusEmail, vm.effects.first())
        assertEquals(0, h.api.requests.size)
    }

    @Test fun rateLimitShowsWhenToTryAgain() = test {
        val h = AuthHarness()
        h.api.routes["POST /v1/auth/email/start"] = {
            respond(FakeApi.error("RATE_LIMITED", ""","details":{"retryAfterSeconds":540}"""), HttpStatusCode.TooManyRequests, FakeApi.JSON)
        }
        val vm = SignInViewModel(h.repository)
        vm.onEmailChange("bawo@example.com")
        vm.onContinue()
        // HTTP completes on Ktor's dispatcher, not virtual time: wait for the state change itself.
        assertEquals(BannerText("Too many attempts.", "Try again in 9 minutes."), vm.state.first { it.banner != null }.banner)
    }

    @Test fun slowRequestsOfferARetryAfterTenSeconds() = test {
        val h = AuthHarness()
        h.api.routes["POST /v1/auth/email/start"] = { awaitCancellation() }
        val vm = SignInViewModel(h.repository)
        vm.onEmailChange("bawo@example.com")
        vm.onContinue()
        advanceTimeBy(SignInViewModel.SLOW_AFTER_MS - 1)
        runCurrent()
        assertFalse(vm.state.value.slow)
        advanceTimeBy(2)
        runCurrent()
        assertTrue(vm.state.value.slow)
    }

    @Test fun wrongCodeKeepsTheCodeAndExplainsTheNextStep() = test {
        val h = AuthHarness()
        h.api.routes["POST /v1/auth/email/verify"] = {
            respond(FakeApi.error("CODE_INVALID", ""","details":{"attemptsRemaining":3}"""), HttpStatusCode.BadRequest, FakeApi.JSON)
        }
        val vm = CodeViewModel(h.repository)
        vm.start("bawo@example.com")
        vm.onCodeChange("12 34 56") // pasted with spaces: digits only, auto-submits at six
        val after = vm.state.first { it.banner != null }
        assertEquals("123456", after.code)
        assertEquals(BannerText("That code didn't work.", "Check the latest email or send a new code."), after.banner)
        assertIs<AuthState.SignedOut>(h.repository.state.value)
    }

    @Test fun expiredCodeClearsTheFieldAndResendRespectsTheCooldown() = test {
        val h = AuthHarness()
        h.api.routes["POST /v1/auth/email/verify"] = { respond(FakeApi.error("CODE_EXPIRED"), HttpStatusCode.Gone, FakeApi.JSON) }
        h.api.routes["POST /v1/auth/email/start"] = { respond("{}", HttpStatusCode.Accepted, FakeApi.JSON) }
        val vm = CodeViewModel(h.repository)
        vm.start("bawo@example.com")
        runCurrent()
        vm.onResend()
        runCurrent()
        assertEquals(0, h.api.count("POST /v1/auth/email/start"), "cooldown blocks immediate resend")

        vm.onCodeChange("654321")
        val expired = vm.state.first { it.banner != null }
        assertEquals("", expired.code)
        assertEquals("That code has expired.", expired.banner?.lead)

        advanceTimeBy(CodeViewModel.RESEND_COOLDOWN_S * 1_000L)
        runCurrent()
        vm.onResend()
        assertEquals("New code sent.", vm.state.first { it.banner?.lead == "New code sent." }.banner?.lead)
        assertEquals(1, h.api.count("POST /v1/auth/email/start"))
    }

    @Test fun correctCodeSignsIn() = test {
        val h = AuthHarness()
        h.api.routes["POST /v1/auth/email/verify"] = { respond(FakeApi.session("a1", "r1", isNew = true), HttpStatusCode.OK, FakeApi.JSON) }
        h.api.routes["GET /v1/me"] = { respond(FakeApi.ME, HttpStatusCode.OK, FakeApi.JSON) }
        val vm = CodeViewModel(h.repository)
        vm.start("bawo@example.com")
        vm.onCodeChange("123456")
        assertEquals(AuthState.SignedIn("u-1", "bawo@example.com"), h.repository.state.first { it is AuthState.SignedIn })
    }
}
