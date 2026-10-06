package app.docvault.ui.profile

import app.docvault.data.auth.ClosedAccount
import app.docvault.data.auth.StoredSession
import app.docvault.data.privacy.PrivacyApi
import app.docvault.testing.AuthHarness
import app.docvault.testing.FakeApi
import app.docvault.testing.FakeOfflineStore
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
class DeleteAllViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun harness() = AuthHarness().apply {
        sessions.save(StoredSession("a1", "r1", "u-1", "bawo@example.com"))
        api.routes["GET /v1/me"] = { respond(FakeApi.ME.replace("\"documentCount\":0", "\"documentCount\":44"), HttpStatusCode.OK, FakeApi.JSON) }
        api.routes["POST /v1/auth/reauth/start"] = { respond("", HttpStatusCode.Accepted) }
    }

    private fun vm(h: AuthHarness) = DeleteAllViewModel(PrivacyApi(h.client), h.authApi, FakeOfflineStore(), h.local, h.repository)

    @Test fun nothingHappensUntilTheBoxIsTickedAndDeleteIsTyped() = runTest(dispatcher) {
        val h = harness()
        val vm = vm(h)
        // The mock engine answers on its own thread: wait on state rather than virtual time.
        assertEquals(44, vm.state.first { it.me != null }.me?.documentCount)
        vm.confirmed(); advanceUntilIdle()
        assertEquals(0, h.api.count("POST /v1/auth/reauth/start"))
        vm.tick(true); vm.type("delete")
        assertFalse(vm.state.value.canDelete, "the word must be typed in capitals")
        vm.type("DELETE")
        assertTrue(vm.state.value.canDelete)
        vm.confirmed()
        assertEquals(DeleteStep.EnterCode("bawo@example.com"), vm.state.first { it.step is DeleteStep.EnterCode }.step)
        assertEquals(1, h.api.count("POST /v1/auth/reauth/start"))
    }

    @Test fun aWrongCodeStaysOnTheCodeStepWithAMessage() = runTest(dispatcher) {
        val h = harness()
        h.api.routes["POST /v1/auth/reauth/verify"] = { respond(FakeApi.error("CODE_INVALID"), HttpStatusCode.BadRequest, FakeApi.JSON) }
        val vm = vm(h)
        vm.state.first { it.me != null }
        vm.tick(true); vm.type("DELETE"); vm.confirmed()
        vm.state.first { it.step is DeleteStep.EnterCode }
        vm.submitCode("000000")
        vm.state.first { it.error != null }
        assertIs<DeleteStep.EnterCode>(vm.state.value.step)
        assertEquals("That code isn't right. Check the email and try again.", vm.state.value.error)
        assertEquals(0, h.api.count("POST /v1/account/delete"))
    }

    @Test fun theRightCodeDeletesThenWipesThePhoneKeepingOnlyTheReceipt() = runTest(dispatcher) {
        val h = harness()
        h.api.routes["POST /v1/auth/reauth/verify"] = { respond("""{"reauthToken":"tok","expiresAt":"2026-10-06T10:00:00Z"}""", HttpStatusCode.OK, FakeApi.JSON) }
        h.api.routes["POST /v1/account/delete"] = { req ->
            assertEquals("""{"reauthToken":"tok","confirm":"DELETE"}""", h.api.bodyOf(req))
            respond("""{"reference":"DV-7F3K-2026"}""", HttpStatusCode.Accepted, FakeApi.JSON)
        }
        val vm = vm(h)
        vm.state.first { it.me != null }
        vm.tick(true); vm.type("DELETE"); vm.confirmed()
        vm.state.first { it.step is DeleteStep.EnterCode }
        vm.submitCode("123456")
        h.repository.closed.first { it != null }
        assertEquals(ClosedAccount("DV-7F3K-2026", "bawo@example.com", 44), h.repository.closed.value)
        assertNull(h.sessions.load(), "session removed")
        assertEquals(1, h.local.wipes, "local data wiped")
        h.repository.dismissClosed()
        assertNull(h.repository.closed.value)
    }
}
