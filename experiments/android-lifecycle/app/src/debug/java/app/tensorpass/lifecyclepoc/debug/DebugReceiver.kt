package app.tensorpass.lifecyclepoc.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.tensorpass.lifecyclepoc.LifecyclePocApp
import app.tensorpass.lifecyclepoc.PocMode
import app.tensorpass.lifecyclepoc.session.EndReason

/**
 * Automation hooks for the reproduction scripts and the instrumentation tests:
 *
 *  - SET_MODE  --es mode <MODE>   persist a mode override (used when the launcher-icon
 *                                    relaunch cannot carry an intent extra)
 *  - LOCK                            explicit wallet lock through the live runtime
 *  - UNLOCK                          unlock through the live runtime
 *  - DUMP_DIAGNOSTICS                replay the diagnostic ring to logcat (TP-Diagnostics)
 *
 * Exported by design so `adb shell am` can drive it; this is test tooling, not product
 * surface.
 */
class DebugReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as LifecyclePocApp
        when (intent.action) {
            ACTION_SET_MODE -> {
                val mode = intent.getStringExtra(EXTRA_MODE)
                app.setModeOverride(mode)
            }

            ACTION_LOCK -> app.runtimeForCommands().lock(EndReason.EXPLICIT_LOCK)

            ACTION_UNLOCK -> app.runtimeForCommands().unlock()

            ACTION_PROCESS_SETUP -> {
                val runtime = app.appRuntime
                runtime.resetForTesting()
                runtime.startSession("pd-site")
                runtime.unlock()
                reportState(app)
            }

            ACTION_PROCESS_STATE -> reportState(app)

            ACTION_DUMP -> app.diagnostics.snapshot().forEach {
                android.util.Log.i(DUMP_TAG, it)
            }
        }
    }

    private fun reportState(app: LifecyclePocApp) {
        val runtime = app.appRuntime
        val state = "pid=${android.os.Process.myPid()} locked=${runtime.walletLocked.value} " +
            "sessions=${runtime.sessions.value.size} deadline=${runtime.autoLockDeadlineMs.value ?: "none"}"
        // am broadcast uses an ordered broadcast and prints result data.
        if (isOrderedBroadcast) {
            resultCode = 0
            resultData = state
        }
        android.util.Log.i(DUMP_TAG, state)
    }

    companion object {
        const val ACTION_SET_MODE = "app.tensorpass.lifecyclepoc.SET_MODE"
        const val ACTION_LOCK = "app.tensorpass.lifecyclepoc.LOCK"
        const val ACTION_UNLOCK = "app.tensorpass.lifecyclepoc.UNLOCK"
        const val ACTION_PROCESS_SETUP = "app.tensorpass.lifecyclepoc.PROCESS_DEATH_SETUP"
        const val ACTION_PROCESS_STATE = "app.tensorpass.lifecyclepoc.PROCESS_DEATH_STATE"
        const val ACTION_DUMP = "app.tensorpass.lifecyclepoc.DUMP_DIAGNOSTICS"
        const val EXTRA_MODE = PocMode.EXTRA_MODE
        private const val DUMP_TAG = "TP-Diagnostics"
    }
}
