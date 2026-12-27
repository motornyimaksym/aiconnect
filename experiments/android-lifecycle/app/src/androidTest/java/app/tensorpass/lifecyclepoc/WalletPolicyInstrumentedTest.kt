package app.tensorpass.lifecyclepoc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.tensorpass.lifecyclepoc.session.EndReason
import app.tensorpass.lifecyclepoc.session.StreamState

/**
 * Wallet policy on the real platform: auto-lock in background, explicit lock, independent
 * termination, streaming while backgrounded, pending approval, deadline preservation.
 */
class WalletPolicyInstrumentedTest : PocTestBase() {

    @Test
    fun tc09_autoLock_expiresInBackground_andEndsSessions() {
        // A 3-second deadline, configured through the launch intent.
        Poc.launchWallet(mode = "ownership_fix", autoLockSeconds = 3)
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a")
        runtime.unlock()
        assertFalse(runtime.walletLocked.value)

        Poc.pressHome()
        Poc.waitUntil("wallet auto-locked in the background", timeoutMs = 20_000) {
            runtime.walletLocked.value
        }

        assertTrue(runtime.sessions.value.isEmpty())
        assertEquals(EndReason.AUTO_LOCK, runtime.lastEndReason.value)
        assertNull(runtime.autoLockDeadlineMs.value)
    }

    @Test
    fun tc10_explicitLock_terminatesEverySession() {
        Poc.launchWallet(mode = "ownership_fix")
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a")
        runtime.startSession("site-b")
        runtime.unlock()

        runtime.lock(EndReason.EXPLICIT_LOCK)

        assertTrue(runtime.walletLocked.value)
        assertEquals(0, runtime.sessions.value.size)
        assertEquals(EndReason.EXPLICIT_LOCK, runtime.lastEndReason.value)
    }

    @Test
    fun tc12_streaming_continuesWhileBackgrounded() {
        Poc.launchWallet(mode = "ownership_fix")
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a")
        runtime.startStream("site-a")

        Poc.pressHome()
        Poc.waitUntil("activity stopped", timeoutMs = 10_000) { Poc.app().diagnostics.contains("event=ON_STOP") }

        // The stream belongs to the runtime scope, not the UI: chunks must keep arriving
        // while the app is in the background (issue #1098 hypothesis check).
        Poc.waitUntil("stream advanced while backgrounded", timeoutMs = 15_000) {
            runtime.stream.value.chunks >= 3
        }
        assertTrue("stream must still be running in background", runtime.stream.value.running)

        // Returning to the foreground lets it finish.
        Poc.launchWallet(action = android.content.Intent.ACTION_MAIN)
        Poc.waitUntil("stream finished", timeoutMs = 15_000) { runtime.stream.value.finished }
        assertEquals(StreamState.TOTAL_STREAM_CHUNKS, runtime.stream.value.chunks)
    }

    @Test
    fun tc13_independentSessionTermination_keepsOthers() {
        Poc.launchWallet(mode = "ownership_fix")
        val runtime = Poc.activeRuntime()
        runtime.startSession("keep")
        runtime.startSession("drop")
        runtime.unlock()

        runtime.endSession("drop", EndReason.EXPLICIT_END)

        assertEquals(listOf("keep"), runtime.sessions.value.map { it.id })
        assertTrue(runtime.sessions.value.single().authorized)
        assertFalse("ending one session is not a lock", runtime.walletLocked.value)
        assertEquals(EndReason.EXPLICIT_END, runtime.lastEndReason.value)
    }

    @Test
    fun tc15_pendingApproval_backCancelsItWithoutBackgrounding() {
        Poc.launchWallet(mode = "combined")
        val activity = Poc.currentActivity()!!
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a")
        runtime.unlock()
        runtime.requestApproval("https://approval.example")

        Poc.pressBack()

        Poc.waitUntil("approval cancelled by Back", timeoutMs = 10_000) {
            Poc.app().diagnostics.contains("pending approval cancelled")
        }
        assertNull(runtime.pendingApproval.value)
        assertFalse("cancelling an approval must not finish the task", activity.isFinishing)
        assertFalse("cancelling an approval must not background the task",
            Poc.app().diagnostics.contains("task moved to background"))
        assertEquals(1, runtime.sessions.value.size)
    }

    @Test
    fun tc18_autoLockDeadline_preservedAcrossForegroundChanges() {
        Poc.launchWallet(mode = "ownership_fix")
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a")
        runtime.unlock()
        val deadline = runtime.autoLockDeadlineMs.value
        assertTrue("deadline must be set on unlock", deadline != null)

        // Background, return, background, return: the absolute deadline must not move.
        val stopsBefore = Poc.countOccurrences("event=ON_STOP")
        val intentsBefore = Poc.countOccurrences("onNewIntent")

        Poc.pressHome()
        Poc.waitUntil("stopped") { Poc.countOccurrences("event=ON_STOP") > stopsBefore }
        Poc.launchWallet(action = android.content.Intent.ACTION_MAIN)
        Poc.waitUntil("relaunched") { Poc.countOccurrences("onNewIntent") > intentsBefore }

        val stopsBefore2 = Poc.countOccurrences("event=ON_STOP")
        Poc.pressHome()
        Poc.waitUntil("stopped again") { Poc.countOccurrences("event=ON_STOP") > stopsBefore2 }
        Poc.launchWallet(action = android.content.Intent.ACTION_MAIN)
        Poc.waitUntil("relaunched again") { Poc.countOccurrences("onNewIntent") > intentsBefore + 1 }

        assertEquals("the configured deadline must survive lifecycle changes", deadline, runtime.autoLockDeadlineMs.value)
        assertFalse(runtime.walletLocked.value)
        assertEquals(1, runtime.sessions.value.size)
    }
}
