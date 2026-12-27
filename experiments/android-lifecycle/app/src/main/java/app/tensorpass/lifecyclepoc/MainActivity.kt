package app.tensorpass.lifecyclepoc

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tensorpass.lifecyclepoc.navigation.RootBackDecision
import app.tensorpass.lifecyclepoc.navigation.RootBackHandler
import app.tensorpass.lifecyclepoc.navigation.RootBackState
import app.tensorpass.lifecyclepoc.session.ConnectionState
import app.tensorpass.lifecyclepoc.session.EndReason
import app.tensorpass.lifecyclepoc.session.MockSession
import app.tensorpass.lifecyclepoc.session.StreamState
import app.tensorpass.lifecyclepoc.session.WalletRuntime
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The wallet Activity of the proof of concept.
 *
 * Owns three concerns and keeps them apart:
 *  1. Presentation and navigation (Compose, [ScreenModel], the Back dispatcher).
 *  2. The handover entry points (launcher MAIN intent, external VIEW intent).
 *  3. Ownership wiring per [PocMode]: broken_ownership and navigation_fix keep the [WalletRuntime] inside this
 *     instance and locks it in [onDestroy]; ownership_fix and combined use the Application-scoped
 *     runtime, so no lifecycle callback here may end a session.
 */
class MainActivity : ComponentActivity() {

    private lateinit var app: LifecyclePocApp
    private lateinit var mode: PocMode

    /** The runtime this Activity instance currently uses (see [PocMode] ownership axes). */
    lateinit var activeRuntime: WalletRuntime
        private set

    private var activityScope: CoroutineScope? = null

    private val instanceId = "act-${++INSTANCE_COUNTER}"

    /** Internal (not private) so instrumentation tests can drive screen navigation directly. */
    val screenModel: ScreenModel by viewModels()

    private val showOverlay = mutableStateOf(false)
    private val lifecycleLabel = mutableStateOf(Lifecycle.Event.ON_CREATE.toString())

    private var launchAction: String = "(none)"
    private var launchData: String = "(none)"

    private lateinit var backHandler: RootBackHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as LifecyclePocApp
        mode = savedInstanceState?.getString(PocMode.EXTRA_MODE)?.let { PocMode.fromName(it) } ?: resolveMode()
        launchAction = intent.action ?: "(none)"
        launchData = intent.data?.toString() ?: "(none)"

        diagnostics().log(
            "LIFECYCLE",
            "onCreate instance=$instanceId pid=${Process.myPid()} task=$taskId isTaskRoot=$isTaskRoot " +
                "action=$launchAction data=$launchData flags=0x${Integer.toHexString(intent.flags)} mode=$mode",
        )

        if (mode.ownsSessionsInActivity) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            activityScope = scope
            activeRuntime = WalletRuntime(app.monotonicClock, scope, diagnostics()::log)
            activeRuntime.startConnectionServer()
            diagnostics().log("OWNERSHIP", "activity-scoped runtime created instance=$instanceId")
        } else {
            activeRuntime = app.appRuntime
        }

        applyIntentOverrides(intent)
        // A restored VIEW intent is historical. Never recreate a terminated session from it.
        if (savedInstanceState == null) handleHandover(intent)
        setupBackDispatcher()
        app.onActivityCreated(this)
        observeLifecycle()

        setContent {
            MaterialTheme {
                val sessions by activeRuntime.sessions.collectAsStateWithLifecycle()
                val walletLocked by activeRuntime.walletLocked.collectAsStateWithLifecycle()
                val deadlineMs by activeRuntime.autoLockDeadlineMs.collectAsStateWithLifecycle()
                val pendingApproval by activeRuntime.pendingApproval.collectAsStateWithLifecycle()
                val stream by activeRuntime.stream.collectAsStateWithLifecycle()
                val serverRunning by activeRuntime.connectionServerRunning.collectAsStateWithLifecycle()
                val showSettings by screenModel.showSettings.collectAsStateWithLifecycle()
                val diagVersion by app.diagnostics.version.collectAsStateWithLifecycle()

                var nowMs by remember { mutableStateOf(app.monotonicClock.nowMs()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        nowMs = app.monotonicClock.nowMs()
                        delay(500)
                    }
                }

                Scaffold { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (showSettings) {
                            SettingsScreen(onClose = { screenModel.closeSettings() })
                        } else {
                            WalletScreen(
                                mode = mode,
                                instanceId = instanceId,
                                pid = Process.myPid(),
                                taskId = taskId,
                                taskRoot = isTaskRoot,
                                launchAction = launchAction,
                                lifecycleLabel = lifecycleLabel.value,
                                sessions = sessions,
                                walletLocked = walletLocked,
                                deadlineMs = deadlineMs,
                                pendingApproval = pendingApproval,
                                stream = stream,
                                serverRunning = serverRunning,
                                nowMs = nowMs,
                                events = remember(diagVersion) {
                                    app.diagnostics.snapshot().takeLast(8).asReversed()
                                },
                                runtime = activeRuntime,
                                onOpenSettings = { screenModel.openSettings() },
                                onShowOverlay = { showOverlay.value = true },
                                onRecreate = { recreate() },
                                onClearEvents = { app.diagnostics.clear() },
                            )
                        }
                    }
                }

                if (showOverlay.value) {
                    AlertDialog(
                        onDismissRequest = { showOverlay.value = false },
                        confirmButton = {
                            TextButton(onClick = { showOverlay.value = false }) { Text("Dismiss") }
                        },
                        title = { Text("Overlay") },
                        text = {
                            Text("A visible overlay must keep Back for dismissal; the root Back handler must not background the task.")
                        },
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(PocMode.EXTRA_MODE, mode.name)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        diagnostics().log(
            "LIFECYCLE",
            "onNewIntent instance=$instanceId action=${intent.action} data=${intent.data} " +
                "flags=0x${Integer.toHexString(intent.flags)} task=$taskId",
        )
        handleHandover(intent)
    }

    override fun onDestroy() {
        diagnostics().log(
            "LIFECYCLE",
            "onDestroy instance=$instanceId finishing=$isFinishing " +
                "changingConfigurations=$isChangingConfigurations task=$taskId",
        )
        if (mode.ownsSessionsInActivity) {
            // Every destruction path releases the Activity-owned runtime, including rotation.
            activeRuntime.stopConnectionServer("activity_destroyed")
            activeRuntime.lock(EndReason.ACTIVITY_DESTROYED)
            activeRuntime.shutdown()
            activityScope?.cancel()
            activityScope = null
            diagnostics().log("OWNERSHIP", "sessions discarded with instance=$instanceId")
        }
        app.onActivityDestroyed(this)
        super.onDestroy()
    }

    // ---- mode and intent -------------------------------------------------------

    private fun resolveMode(): PocMode {
        intent.getStringExtra(PocMode.EXTRA_MODE)?.let { return PocMode.fromName(it) }
        app.modeOverride()?.let { return PocMode.fromName(it) }
        val info = packageManager.getActivityInfo(
            ComponentName(this, MainActivity::class.java),
            PackageManager.GET_META_DATA,
        )
        info.metaData?.getString(PocMode.META_DATA_MODE)?.let { return PocMode.fromName(it) }
        return PocMode.BROKEN_OWNERSHIP
    }

    private fun applyIntentOverrides(intent: Intent) {
        val autoLockSeconds = intent.getLongExtra(PocMode.EXTRA_AUTO_LOCK_SECONDS, -1L)
        if (autoLockSeconds > 0) {
            activeRuntime.autoLockDurationMs = autoLockSeconds * 1000L
            diagnostics().log("MODE", "autoLockSeconds override=$autoLockSeconds")
        }
    }

    /** Mirrors AI Connect's handover: an ACTION_VIEW intent carries the session to the app. */
    private fun handleHandover(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        if (data.scheme != "lifecyclepoc" || data.host != "open") return
        val sessionId = data.getQueryParameter("session")
        val url = data.getQueryParameter("url")
        diagnostics().log("HANDOVER", "session=$sessionId url=$url")
        activeRuntime.startSession(id = sessionId, origin = url ?: "external://handover")
    }

    // ---- Back handling ----------------------------------------------------------

    private fun setupBackDispatcher() {
        if (!mode.movesTaskToBackOnRootBack) {
            // Only in-app navigation is intercepted. Root Back is owned by the platform.
            val settingsBack = object : androidx.activity.OnBackPressedCallback(screenModel.canNavigateBack()) {
                override fun handleOnBackPressed() {
                    screenModel.closeSettings()
                    diagnostics().log("BACK", "popped in-app navigation instance=$instanceId")
                }
            }
            onBackPressedDispatcher.addCallback(this, settingsBack)
            lifecycleScope.launch {
                screenModel.showSettings.collect { settingsBack.isEnabled = it }
            }
            diagnostics().log("BACK", "mode=$mode uses platform root Back")
            return
        }
        backHandler = RootBackHandler(
            moveTaskToBack = { moveTaskToBack(false) },
            finish = { if (!isFinishing && !isDestroyed) finish() },
            cancelApproval = { activeRuntime.cancelApproval() },
        )
        // Registered once, owned by the lifecycle: no duplicate callbacks, no leaks.
        // OnBackPressedCallback is an abstract class (not a SAM interface), hence the
        // explicit object expression.
        onBackPressedDispatcher.addCallback(
            this,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackStarted(backEvent: androidx.activity.BackEventCompat) {
                    diagnostics().log("BACK", "predictive back: started")
                }

                override fun handleOnBackProgressed(backEvent: androidx.activity.BackEventCompat) {
                    diagnostics().log("BACK", "predictive back: progressed")
                }

                override fun handleOnBackCancelled() {
                    diagnostics().log("BACK", "predictive back: cancelled")
                }

                override fun handleOnBackPressed() {
                    if (isFinishing || isDestroyed) return
                    val runtime = activeRuntime
                    val state = RootBackState(
                        atNavigationRoot = !screenModel.canNavigateBack(),
                        hasActiveExternalSessions = runtime.sessions.value.any {
                            it.authorized && it.connection != ConnectionState.CLOSED
                        },
                        hasPendingApproval = runtime.pendingApproval.value != null,
                        hasVisibleOverlay = showOverlay.value,
                        canNavigateBackInApp = screenModel.canNavigateBack(),
                        canWebViewNavigateBack = false, // no WebView in the PoC; parity field kept
                        isTaskRoot = isTaskRoot,
                        inMultiWindow = isInMultiWindowMode,
                    )
                    when (val outcome = backHandler.handle(state)) {
                        RootBackDecision.MoveTaskToBack ->
                            diagnostics().log("BACK", "root back: task moved to background instance=$instanceId task=$taskId")

                        RootBackDecision.FallbackFinish ->
                            diagnostics().log("BACK", "root back: moveTaskToBack returned false; finishing instance=$instanceId")

                        RootBackDecision.CancelPendingApproval ->
                            diagnostics().log("BACK", "root back: pending approval cancelled instance=$instanceId")

                        RootBackDecision.DefaultBack -> {
                            isEnabled = false
                            try {
                                defaultBack()
                            } finally {
                                isEnabled = true
                            }
                        }
                    }
                }
            },
        )
    }

    /** Pop local navigation first, then delegate to the dispatcher with our callback disabled. */
    private fun defaultBack() {
        if (screenModel.canNavigateBack()) {
            screenModel.closeSettings()
            diagnostics().log("BACK", "popped in-app navigation instance=$instanceId")
        } else {
            diagnostics().log("BACK", "default back: delegate instance=$instanceId task=$taskId")
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun observeLifecycle() {
        lifecycle.addObserver(object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                lifecycleLabel.value = event.toString()
                diagnostics().log("LIFECYCLE", "event=$event instance=$instanceId")
            }
        })
    }

    private fun diagnostics() = app.diagnostics

    private companion object {
        var INSTANCE_COUNTER = 0
    }
}

// ---------------------------------------------------------------------------
// Compose UI
// ---------------------------------------------------------------------------

@Composable
private fun WalletScreen(
    mode: PocMode,
    instanceId: String,
    pid: Int,
    taskId: Int,
    taskRoot: Boolean,
    launchAction: String,
    lifecycleLabel: String,
    sessions: List<MockSession>,
    walletLocked: Boolean,
    deadlineMs: Long?,
    pendingApproval: String?,
    stream: StreamState,
    serverRunning: Boolean,
    nowMs: Long,
    events: List<String>,
    runtime: WalletRuntime,
    onOpenSettings: () -> Unit,
    onShowOverlay: () -> Unit,
    onRecreate: () -> Unit,
    onClearEvents: () -> Unit,
) {
    Text("TensorPass Lifecycle PoC", style = MaterialTheme.typography.headlineSmall)

    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Mode: ${mode.name}", style = MaterialTheme.typography.titleMedium)
            Text("Activity instance: $instanceId")
            Text("Process id: $pid")
            Text("Task id: $taskId   isTaskRoot: $taskRoot")
            Text("Launch intent: $launchAction")
            Text("Last lifecycle event: $lifecycleLabel")
            Text("Mock connection server: ${if (serverRunning) "running" else "stopped"}")
        }
    }

    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Wallet: ${if (walletLocked) "LOCKED" else "unlocked"}",
                style = MaterialTheme.typography.titleMedium,
            )
            val remaining = if (!walletLocked && deadlineMs != null) (deadlineMs - nowMs).coerceAtLeast(0) else null
            Text(
                when {
                    walletLocked -> "Unlock to start the auto-lock deadline."
                    remaining != null -> "Auto-lock in ${formatCountdown(remaining)} (deadline preserved across foreground changes)."
                    else -> "No auto-lock deadline."
                },
            )
            Text("Active synthetic sessions: ${sessions.count { it.authorized }}")
            Text("Last termination reason: ${runtime.lastEndReason.value?.name ?: "-"}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { runtime.unlock() }, enabled = walletLocked) { Text("Unlock") }
                Button(onClick = { runtime.lock(EndReason.EXPLICIT_LOCK) }, enabled = !walletLocked) {
                    Text("Lock wallet")
                }
            }
        }
    }

    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sessions (${sessions.size})", style = MaterialTheme.typography.titleMedium)
            sessions.forEach { session ->
                SessionRow(session = session, runtime = runtime)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { runtime.startSession() }) { Text("Start session") }
                OutlinedButton(onClick = { runtime.startSession(origin = "synthetic://second.example") }) {
                    Text("Start second session")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { runtime.startStream(sessions.firstOrNull()?.id) },
                    enabled = !stream.running,
                ) { Text("Simulate streaming") }
                OutlinedButton(onClick = { runtime.requestApproval("synthetic://approval.example") }) {
                    Text("Start approval")
                }
            }
            if (stream.running || stream.finished) {
                Text(
                    "Stream: ${stream.chunks}/${stream.totalChunks} chunks" +
                        (if (stream.finished) " (finished)" else if (stream.running) " (running)" else ""),
                )
            }
            pendingApproval?.let {
                Text("Pending approval: $it — Back at the root cancels it (TC15 policy).")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { runtime.resolveApproval(true) }) { Text("Approve") }
                    OutlinedButton(onClick = { runtime.resolveApproval(false) }) { Text("Deny") }
                }
            }
        }
    }

    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Navigation & debug", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenSettings) { Text("Open Settings") }
                OutlinedButton(onClick = onShowOverlay) { Text("Show overlay") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRecreate) { Text("Recreate Activity") }
                OutlinedButton(onClick = onClearEvents) { Text("Clear events") }
            }
        }
    }

    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Recent events", style = MaterialTheme.typography.titleMedium)
            events.forEach { line ->
                Text(line.substringAfter(' ', line), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SessionRow(session: MockSession, runtime: WalletRuntime) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("${session.id}  [${session.connection}]")
            Text(session.origin, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(
            onClick = {
                if (session.connection == ConnectionState.TEMP_CLOSED) runtime.reconnect(session.id)
                else runtime.simulateTemporaryDisconnect(session.id)
            },
        ) {
            Text(if (session.connection == ConnectionState.TEMP_CLOSED) "Reconnect" else "Drop socket")
        }
        OutlinedButton(onClick = { runtime.endSession(session.id, EndReason.EXPLICIT_END) }) {
            Text("End")
        }
    }
}

@Composable
private fun SettingsScreen(onClose: () -> Unit) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Text(
            "A pushed screen. Back here must pop this screen, never background the task " +
                "(issue #972: the back gesture in Settings closed the app).",
        )
        Button(onClick = onClose) { Text("Close Settings") }
    }
}

private fun formatCountdown(ms: Long): String {
    val totalSeconds = ms / 1000
    return String.format(java.util.Locale.ROOT, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}
