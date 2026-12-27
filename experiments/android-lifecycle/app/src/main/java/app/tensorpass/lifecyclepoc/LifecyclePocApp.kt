package app.tensorpass.lifecyclepoc

import android.app.Application
import android.os.Process
import android.os.SystemClock
import app.tensorpass.lifecyclepoc.session.MonotonicClock
import app.tensorpass.lifecyclepoc.session.WalletRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.lang.ref.WeakReference

/**
 * The process-scoped home of the application-owned wallet runtime (ownership_fix and combined).
 *
 * The runtime outlives every Activity: destroying or recreating the UI never touches the
 * sessions, the auto-lock deadline, or the mock connection server. Nothing here is a
 * guarantee of process survival by itself; it only models "the session manager owns the
 * sessions, the UI does not" (ownership fix).
 */
class LifecyclePocApp : Application() {

    val diagnostics = DiagnosticLog()

    val monotonicClock: MonotonicClock = object : MonotonicClock {
        override fun nowMs(): Long = SystemClock.elapsedRealtime()
    }

    /** The scope the app-owned runtime's jobs (auto-lock polling, streams) run in. */
    val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val appRuntime: WalletRuntime by lazy {
        WalletRuntime(monotonicClock, workerScope, diagnostics::log).also {
            it.startConnectionServer()
            diagnostics.log("RUNTIME", "app-scoped runtime created pid=${Process.myPid()}")
        }
    }

    /** The live Activity, weakly, so tests and the debug receiver can reach the runtime. */
    @Volatile
    var currentActivity: WeakReference<MainActivity>? = null
        private set

    @Volatile
    var activityCreateCount = 0
        private set

    @Volatile
    var activityDestroyCount = 0
        private set

    fun onActivityCreated(activity: MainActivity) {
        activityCreateCount += 1
        currentActivity = WeakReference(activity)
    }

    fun onActivityDestroyed(activity: MainActivity) {
        activityDestroyCount += 1
        if (currentActivity?.get() === activity) {
            currentActivity = null
        }
    }

    /** The runtime automation commands should act on: the live Activity's, else the app's. */
    fun runtimeForCommands(): WalletRuntime = currentActivity?.get()?.activeRuntime ?: appRuntime

    fun modeOverride(): String? =
        getSharedPreferences(PocMode.PREFS_NAME, MODE_PRIVATE).getString(PocMode.KEY_MODE, null)

    fun setModeOverride(mode: String?) {
        getSharedPreferences(PocMode.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(PocMode.KEY_MODE, mode)
            .apply()
        diagnostics.log("MODE", "override set to ${mode ?: "(cleared)"}")
    }

    override fun onCreate() {
        super.onCreate()
        diagnostics.log("PROCESS", "start pid=${Process.myPid()}")
    }
}
