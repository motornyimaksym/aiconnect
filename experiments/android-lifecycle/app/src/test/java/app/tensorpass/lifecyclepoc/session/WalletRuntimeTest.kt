package app.tensorpass.lifecyclepoc.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A clock the test moves by hand; no wall time, no flakiness. */
private class FakeClock(var now: Long = 1_000_000L) : MonotonicClock {
    override fun nowMs(): Long = now
}

@OptIn(ExperimentalCoroutinesApi::class)
class WalletRuntimeTest {

    private fun runtime(clock: FakeClock, scope: kotlinx.coroutines.CoroutineScope) =
        WalletRuntime(clock, scope, autoLockLoopEnabled = false)

    @Test
    fun `lock clears pending authorization`() = runTest {
        val wallet = runtime(FakeClock(), this)
        wallet.unlock()
        wallet.requestApproval("https://site.example")
        wallet.lock(EndReason.EXPLICIT_LOCK)
        assertNull(wallet.pendingApproval.value)
    }

    @Test
    fun `a fresh runtime starts locked with no sessions and no deadline`() {
        val clock = FakeClock()
        val runtime = runtime(clock, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        assertTrue(runtime.walletLocked.value)
        assertTrue(runtime.sessions.value.isEmpty())
        assertNull(runtime.autoLockDeadlineMs.value)
        assertNull(runtime.lastEndReason.value)
    }

    @Test
    fun `unlock sets an absolute deadline from the configured duration`() {
        val clock = FakeClock(now = 5_000L)
        val runtime = runtime(clock, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        runtime.autoLockDurationMs = 60_000L
        runtime.unlock()

        assertFalse(runtime.walletLocked.value)
        assertEquals(65_000L, runtime.autoLockDeadlineMs.value)
    }

    @Test
    fun `TC09 auto-lock fires exactly at the deadline and ends every session`() = runTest {
        val clock = FakeClock(now = 0L)
        val runtime = runtime(clock, this)
        runtime.autoLockDurationMs = 3_000L
        runtime.startSession("site-a")
        runtime.startSession("site-b")
        runtime.unlock()

        // Just before the deadline: still unlocked, sessions alive.
        clock.now = 2_999L
        runtime.checkAutoLock()
        assertFalse(runtime.walletLocked.value)
        assertEquals(2, runtime.sessions.value.size)

        // At the deadline: locked, all sessions ended with AUTO_LOCK.
        clock.now = 3_000L
        runtime.checkAutoLock()
        assertTrue(runtime.walletLocked.value)
        assertTrue(runtime.sessions.value.isEmpty())
        assertEquals(EndReason.AUTO_LOCK, runtime.lastEndReason.value)
        assertNull(runtime.autoLockDeadlineMs.value)
    }

    @Test
    fun `TC18 the deadline is never extended by polling or unrelated activity`() = runTest {
        val clock = FakeClock(now = 0L)
        val runtime = runtime(clock, this)
        runtime.autoLockDurationMs = 10_000L
        runtime.unlock()
        val deadline = runtime.autoLockDeadlineMs.value

        // Poll many times well before the deadline; the deadline must not move.
        repeat(50) {
            clock.now += 100L
            runtime.checkAutoLock()
        }
        assertEquals(deadline, runtime.autoLockDeadlineMs.value)
        assertFalse(runtime.walletLocked.value)

        // Adding and ending sessions, or an approval, must not touch the deadline either.
        val s = runtime.startSession("x")
        runtime.requestApproval("https://example")
        runtime.endSession(s.id, EndReason.EXPLICIT_END)
        clock.now = 9_999L
        runtime.checkAutoLock()
        assertEquals(deadline, runtime.autoLockDeadlineMs.value)
        assertFalse(runtime.walletLocked.value)

        // One millisecond past it: locked.
        clock.now = 10_000L
        runtime.checkAutoLock()
        assertTrue(runtime.walletLocked.value)
    }

    @Test
    fun `TC10 an explicit lock ends every session with EXPLICIT_LOCK`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        runtime.startSession("site-a")
        runtime.startSession("site-b")
        runtime.startSession("site-c")
        runtime.unlock()

        runtime.lock(EndReason.EXPLICIT_LOCK)

        assertTrue(runtime.walletLocked.value)
        assertTrue(runtime.sessions.value.isEmpty())
        assertEquals(EndReason.EXPLICIT_LOCK, runtime.lastEndReason.value)
        assertNull(runtime.autoLockDeadlineMs.value)
    }

    @Test
    fun `TC13 ending one session leaves the other authorized`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        runtime.startSession("keep")
        runtime.startSession("drop")
        runtime.unlock()

        runtime.endSession("drop", EndReason.EXPLICIT_END)

        assertEquals(listOf("keep"), runtime.sessions.value.map { it.id })
        assertTrue(runtime.sessions.value.single().authorized)
        assertEquals(EndReason.EXPLICIT_END, runtime.lastEndReason.value)
        // The wallet is still unlocked; ending one session is not a lock.
        assertFalse(runtime.walletLocked.value)
    }

    @Test
    fun `a temporary disconnect keeps the session authorized and reconnect restores it`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        runtime.startSession("site-a")

        runtime.simulateTemporaryDisconnect("site-a")
        assertEquals(ConnectionState.TEMP_CLOSED, runtime.sessions.value.single().connection)
        assertTrue("a dropped socket must not terminate the session", runtime.sessions.value.single().authorized)
        assertEquals(1, runtime.sessions.value.size)

        runtime.reconnect("site-a")
        assertEquals(ConnectionState.CONNECTED, runtime.sessions.value.single().connection)
    }

    @Test
    fun `TC12 a synthetic stream runs to completion in the runtime scope`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        runtime.startStream("site-a")

        assertTrue(runtime.stream.value.running)
        assertEquals(0, runtime.stream.value.chunks)

        // Virtual time: the whole stream completes without any wall-clock waiting.
        advanceTimeBy(WalletRuntime.STREAM_CHUNK_MS * StreamState.TOTAL_STREAM_CHUNKS + 1)
        advanceUntilIdle()

        assertEquals(StreamState.TOTAL_STREAM_CHUNKS, runtime.stream.value.chunks)
        assertTrue(runtime.stream.value.finished)
        assertFalse(runtime.stream.value.running)
    }

    @Test
    fun `locking cancels an in-flight stream`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        runtime.startStream("site-a")
        advanceTimeBy(WalletRuntime.STREAM_CHUNK_MS * 3)

        runtime.lock(EndReason.EXPLICIT_LOCK)

        assertFalse(runtime.stream.value.running)
        assertEquals(0, runtime.stream.value.chunks)
        // Advancing further must not resurrect the cancelled stream.
        advanceUntilIdle()
        assertEquals(0, runtime.stream.value.chunks)
    }

    @Test
    fun `the connection server reflects start and stop`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        assertFalse(runtime.connectionServerRunning.value)
        runtime.startConnectionServer()
        assertTrue(runtime.connectionServerRunning.value)
        runtime.stopConnectionServer("activity_destroyed")
        assertFalse(runtime.connectionServerRunning.value)
    }

    @Test
    fun `resetForTesting returns to a pristine locked state`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        runtime.autoLockDurationMs = 5_000L
        runtime.startSession("a")
        runtime.unlock()
        runtime.startStream("a")

        runtime.resetForTesting()

        assertTrue(runtime.walletLocked.value)
        assertTrue(runtime.sessions.value.isEmpty())
        assertNull(runtime.autoLockDeadlineMs.value)
        assertEquals(WalletRuntime.DEFAULT_AUTO_LOCK_MS, runtime.autoLockDurationMs)
        assertFalse(runtime.stream.value.running)
    }

    @Test
    fun `a pending approval is reported and can be resolved or cancelled`() = runTest {
        val clock = FakeClock()
        val runtime = runtime(clock, this)
        val id = runtime.requestApproval("https://example")
        assertNotNull(runtime.pendingApproval.value)
        assertEquals(id, runtime.pendingApproval.value)

        runtime.cancelApproval()
        assertNull(runtime.pendingApproval.value)

        runtime.requestApproval("https://example2")
        runtime.resolveApproval(true)
        assertNull(runtime.pendingApproval.value)
    }
}
