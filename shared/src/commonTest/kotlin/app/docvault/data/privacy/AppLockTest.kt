package app.docvault.data.privacy

import app.docvault.testing.FakeOfflineStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AppLockTest {
    private var clock = 0L
    private fun TestScope.lock(store: FakeOfflineStore = FakeOfflineStore()) =
        AppLock(store, backgroundScope, now = { clock }, graceMs = 30_000)

    @Test fun offByDefault() = runTest(UnconfinedTestDispatcher()) {
        assertEquals(LockState.Open, lock().state.value)
    }

    @Test fun whenOnTheAppStartsLockedUntilTheCheckPasses() = runTest(UnconfinedTestDispatcher()) {
        val store = FakeOfflineStore().apply { putSetting("app_lock", "true") }
        val l = lock(store)
        assertEquals(LockState.Locked, l.state.value)
        l.unlock()
        assertEquals(LockState.Open, l.state.value)
    }

    @Test fun locksAgainOnlyAfterTheGracePeriodInTheBackground() = runTest(UnconfinedTestDispatcher()) {
        val store = FakeOfflineStore().apply { putSetting("app_lock", "true") }
        val l = lock(store)
        l.unlock()
        // A trip to the share sheet or file picker: back within 30 s, no prompt.
        l.onBackground(); clock += 10_000; l.onForeground()
        assertEquals(LockState.Open, l.state.value)
        l.onBackground(); clock += 30_000; l.onForeground()
        assertEquals(LockState.Locked, l.state.value)
    }

    @Test fun turningItOnKeepsTheAppOpenAndTurningItOffUnlocks() = runTest(UnconfinedTestDispatcher()) {
        val l = lock()
        l.setEnabled(true)
        assertEquals(LockState.Open, l.state.value)
        l.onBackground(); clock += 60_000; l.onForeground()
        assertEquals(LockState.Locked, l.state.value)
        l.setEnabled(false)
        assertEquals(LockState.Open, l.state.value)
    }
}
