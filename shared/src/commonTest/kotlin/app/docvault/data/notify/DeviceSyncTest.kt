package app.docvault.data.notify

import app.docvault.data.auth.StoredSession
import app.docvault.data.documents.IncomingShares
import app.docvault.data.documents.PickedFile
import app.docvault.platform.PushTokens
import app.docvault.testing.AuthHarness
import app.docvault.testing.FakeOfflineStore
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceSyncTest {
    private class FakePush(var allowed: Boolean, var tok: String?, override val configured: Boolean = true) : PushTokens {
        override fun notificationsAllowed() = allowed
        override suspend fun token() = tok
        override val refreshed = MutableSharedFlow<String>()
    }

    private fun setup(push: FakePush): Pair<AuthHarness, DeviceSync> {
        val h = AuthHarness()
        h.sessions.save(StoredSession("a1", "r1", "u-1", "bawo@example.com"))
        h.api.routes["PUT /v1/devices/${h.sessions.installId()}"] = { respond("", HttpStatusCode.NoContent) }
        return h to DeviceSync(h.authApi, h.sessions, FakeOfflineStore(), push, "android", "0.9.0")
    }

    @Test fun sendsTheTokenOnceAndAgainOnlyWhenItChanges() = runTest {
        val push = FakePush(allowed = true, tok = "fcm-1")
        val (h, sync) = setup(push)
        sync.sync(); sync.sync()
        val key = "PUT /v1/devices/${h.sessions.installId()}"
        assertEquals(1, h.api.count(key))
        assertEquals("""{"platform":"android","pushToken":"fcm-1","appVersion":"0.9.0"}""", h.api.bodyOf(h.api.requests.last()))
        push.tok = "fcm-2"
        sync.sync()
        assertEquals(2, h.api.count(key))
    }

    @Test fun notificationsTurnedOffOnThePhoneClearsTheTokenOnTheServer() = runTest {
        val push = FakePush(allowed = true, tok = "fcm-1")
        val (h, sync) = setup(push)
        sync.sync()
        push.allowed = false
        sync.sync()
        assertTrue(h.api.bodyOf(h.api.requests.last()).contains("\"pushToken\":null"), "null is sent explicitly")
    }

    @Test fun incomingSharesAreHandedOverOnce() {
        IncomingShares.offer(listOf(PickedFile("file:///a.pdf", "a.pdf", 10, "application/pdf")))
        assertEquals(1, IncomingShares.take().size)
        assertEquals(0, IncomingShares.take().size)
    }
}
