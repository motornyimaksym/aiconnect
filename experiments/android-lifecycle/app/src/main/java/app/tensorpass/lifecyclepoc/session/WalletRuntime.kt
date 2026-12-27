package app.tensorpass.lifecyclepoc.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/** Injectable so timeout tests run on a [FakeClock] instead of wall time. */
interface MonotonicClock {
    fun nowMs(): Long
}

enum class ConnectionState {
    /** The page's socket is open and the session is authorized. */
    CONNECTED,

    /**
     * The socket closed but the app still keeps the session, mirroring the SDK: a closed
     * channel marks the session alive and reconnects when the page becomes visible again
     * (localConnection.ts `closed()` / `markAlive`). The session is NOT terminated.
     */
    TEMP_CLOSED,

    /** Terminated: removed from the registry. */
    CLOSED,
}

enum class EndReason {
    /** The visitor ended this one session. */
    EXPLICIT_END,

    /** An explicit wallet lock ended every session. */
    EXPLICIT_LOCK,

    /** The configured auto-lock deadline expired. */
    AUTO_LOCK,

    /** The owning Activity was destroyed (the broken ownership of mode 1). */
    ACTIVITY_DESTROYED,

    /** A new handover replaced the session the tab held. */
    HANDOVER_REPLACED,
}

data class MockSession(
    val id: String,
    val origin: String,
    val startedAtMs: Long,
    val connection: ConnectionState = ConnectionState.CONNECTED,
    val authorized: Boolean = true,
)

data class StreamState(
    val running: Boolean = false,
    val sessionId: String? = null,
    val chunks: Int = 0,
    val totalChunks: Int = TOTAL_STREAM_CHUNKS,
    val finished: Boolean = false,
) {
    companion object {
        const val TOTAL_STREAM_CHUNKS = 10
    }
}

/**
 * The wallet runtime: synthetic sessions, the lock policy, the mock connection states and
 * the synthetic streaming operation.
 *
 * Ownership of this object is the experiment:
 *  - mode 1 creates one per Activity instance and locks it in onDestroy;
 *  - modes 2 and 3 keep exactly one in the Application for the whole process.
 *
 * The class is pure Kotlin plus coroutines; the clock and the scope are injected, so every
 * timeout behavior is deterministically testable without an emulator.
 */
class WalletRuntime(
    private val clock: MonotonicClock,
    private val scope: CoroutineScope,
    private val onEvent: (category: String, message: String) -> Unit = { _, _ -> },
    /**
     * When false, [unlock] does not start the background polling loop. Unit tests keep it
     * false and drive [checkAutoLock] with the fake clock; the app runs with it true.
     */
    private val autoLockLoopEnabled: Boolean = true,
) {

    private val _sessions = MutableStateFlow<List<MockSession>>(emptyList())
    val sessions = _sessions.asStateFlow()

    private val _walletLocked = MutableStateFlow(true)
    val walletLocked = _walletLocked.asStateFlow()

    /** Absolute deadline (monotonic ms) of the current auto-lock, or null while locked. */
    private val _autoLockDeadlineMs = MutableStateFlow<Long?>(null)
    val autoLockDeadlineMs = _autoLockDeadlineMs.asStateFlow()

    private val _pendingApproval = MutableStateFlow<String?>(null)
    val pendingApproval = _pendingApproval.asStateFlow()

    private val _stream = MutableStateFlow(StreamState())
    val stream = _stream.asStateFlow()

    private val _lastEndReason = MutableStateFlow<EndReason?>(null)
    val lastEndReason = _lastEndReason.asStateFlow()

    private val _connectionServerRunning = MutableStateFlow(false)
    val connectionServerRunning = _connectionServerRunning.asStateFlow()

    var autoLockDurationMs: Long = DEFAULT_AUTO_LOCK_MS
        set(value) {
            require(value > 0) { "autoLockDurationMs must be positive" }
            field = value
        }

    private var autoLockJob: Job? = null
    private var streamJob: Job? = null

    // ---- sessions -------------------------------------------------------------

    fun startSession(id: String? = null, origin: String = "synthetic://page.example"): MockSession {
        val session = MockSession(
            id = id ?: "sess-${UUID.randomUUID().toString().take(8)}",
            origin = origin,
            startedAtMs = clock.nowMs(),
        )
        _sessions.value = _sessions.value + session
        onEvent("SESSION", "start id=${session.id} origin=${session.origin} active=${_sessions.value.size}")
        return session
    }

    fun endSession(id: String, reason: EndReason) {
        val existed = _sessions.value.any { it.id == id }
        _sessions.value = _sessions.value.filterNot { it.id == id }
        if (existed) {
            _lastEndReason.value = reason
            onEvent("SESSION", "end id=$id reason=${reason.name}")
        }
    }

    fun endAll(reason: EndReason) {
        val count = _sessions.value.size
        _sessions.value = emptyList()
        if (count > 0) {
            _lastEndReason.value = reason
            onEvent("SESSION", "endAll count=$count reason=${reason.name}")
        }
    }

    // ---- lock policy ----------------------------------------------------------

    fun lock(reason: EndReason) {
        _walletLocked.value = true
        _autoLockDeadlineMs.value = null
        autoLockJob?.cancel()
        autoLockJob = null
        streamJob?.cancel()
        streamJob = null
        _stream.value = StreamState()
        _pendingApproval.value = null
        endAll(reason)
        onEvent("LOCK", "locked reason=${reason.name}")
    }

    fun unlock() {
        if (!_walletLocked.value) {
            return
        }
        _walletLocked.value = false
        // The deadline is absolute: nothing in the navigation or lifecycle path may extend
        // or reset it (TC18). Only lock() clears it and only a fresh unlock() sets it.
        val deadline = clock.nowMs() + autoLockDurationMs
        _autoLockDeadlineMs.value = deadline
        onEvent("LOCK", "unlocked deadlineMs=$deadline durationMs=$autoLockDurationMs")
        if (autoLockLoopEnabled) {
            autoLockJob?.cancel()
            autoLockJob = scope.launch {
                while (isActive) {
                    checkAutoLock()
                    delay(AUTO_LOCK_POLL_MS)
                }
            }
        }
    }

    /** Fires [lock] with [EndReason.AUTO_LOCK] once [nowMs] reaches the deadline. */
    fun checkAutoLock(nowMs: Long = clock.nowMs()) {
        val deadline = _autoLockDeadlineMs.value ?: return
        if (nowMs >= deadline) {
            lock(EndReason.AUTO_LOCK)
        }
    }

    // ---- mock connection states ----------------------------------------------

    fun setConnection(sessionId: String, state: ConnectionState) {
        _sessions.value = _sessions.value.map {
            if (it.id == sessionId) it.copy(connection = state) else it
        }
        onEvent("CONNECTION", "session=$sessionId state=${state.name}")
    }

    /** Socket closed, session kept (SDK semantics: recoverable, not terminated). */
    fun simulateTemporaryDisconnect(sessionId: String) = setConnection(sessionId, ConnectionState.TEMP_CLOSED)

    fun reconnect(sessionId: String) = setConnection(sessionId, ConnectionState.CONNECTED)

    fun startConnectionServer() {
        if (!_connectionServerRunning.value) {
            _connectionServerRunning.value = true
            onEvent("SERVER", "start")
        }
    }

    fun stopConnectionServer(reason: String) {
        if (_connectionServerRunning.value) {
            _connectionServerRunning.value = false
            onEvent("SERVER", "stop reason=$reason")
        }
    }

    // ---- approvals ------------------------------------------------------------

    fun requestApproval(origin: String): String {
        val id = "approval-${UUID.randomUUID().toString().take(8)}"
        _pendingApproval.value = id
        onEvent("APPROVAL", "requested id=$id origin=$origin")
        return id
    }

    fun resolveApproval(approved: Boolean) {
        val id = _pendingApproval.value ?: return
        _pendingApproval.value = null
        onEvent("APPROVAL", "resolved id=$id approved=$approved")
    }

    /** The cancellation policy for TC15: Back at the root cancels a pending approval. */
    fun cancelApproval() {
        val id = _pendingApproval.value ?: return
        _pendingApproval.value = null
        onEvent("APPROVAL", "cancelled id=$id by root back")
    }

    // ---- synthetic streaming ----------------------------------------------------

    /**
     * The stream job belongs to the runtime's scope, never to a UI scope: backgrounding
     * the Activity must not cancel it (issue #1098's WhileSubscribed(5_000) hypothesis).
     */
    fun startStream(sessionId: String? = null) {
        streamJob?.cancel()
        _stream.value = StreamState(running = true, sessionId = sessionId)
        onEvent("STREAM", "start session=$sessionId chunks=${StreamState.TOTAL_STREAM_CHUNKS}")
        streamJob = scope.launch {
            for (i in 1..StreamState.TOTAL_STREAM_CHUNKS) {
                delay(STREAM_CHUNK_MS)
                _stream.value = _stream.value.copy(chunks = i)
            }
            _stream.value = _stream.value.copy(running = false, finished = true)
            onEvent("STREAM", "finished chunks=${StreamState.TOTAL_STREAM_CHUNKS}")
        }
    }

    fun cancelStream(reason: String) {
        streamJob?.cancel()
        streamJob = null
        _stream.value = StreamState()
        onEvent("STREAM", "cancelled reason=$reason")
    }

    /** Cancels every job this runtime started; used when an owner goes away for good. */
    fun shutdown() {
        autoLockJob?.cancel()
        autoLockJob = null
        streamJob?.cancel()
        streamJob = null
    }

    /** Test isolation hook: back to a pristine, locked, session-less state. */
    fun resetForTesting() {
        shutdown()
        _sessions.value = emptyList()
        _walletLocked.value = true
        _autoLockDeadlineMs.value = null
        _pendingApproval.value = null
        _stream.value = StreamState()
        _lastEndReason.value = null
        _connectionServerRunning.value = false
        autoLockDurationMs = DEFAULT_AUTO_LOCK_MS
    }

    companion object {
        /** The reported production value: 30 minutes. */
        const val DEFAULT_AUTO_LOCK_MS = 30 * 60_000L
        const val AUTO_LOCK_POLL_MS = 250L
        const val STREAM_CHUNK_MS = 300L
    }
}
