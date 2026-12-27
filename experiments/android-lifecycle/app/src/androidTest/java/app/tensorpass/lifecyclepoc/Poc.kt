package app.tensorpass.lifecyclepoc

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.tensorpass.lifecyclepoc.session.WalletRuntime
import org.junit.Assert.fail

/**
 * Shared helpers for the lifecycle tests. Everything here is deadline-based polling:
 * no fixed sleeps, no assumed callback order beyond what the test asserts itself.
 */
object Poc {

    const val PKG = "app.tensorpass.lifecyclepoc"

    fun app(): LifecyclePocApp =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LifecyclePocApp

    fun uiDevice(): UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    fun currentActivity(): MainActivity? = app().currentActivity?.get()

    fun activeRuntime(): WalletRuntime =
        currentActivity()?.activeRuntime ?: error("No live MainActivity; launch one first")

    /** Polls [condition] until true or [timeoutMs] passes; fails the test with [name] on timeout. */
    fun waitUntil(name: String, timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!condition()) {
            if (SystemClock.uptimeMillis() >= deadline) {
                fail("Timed out after ${timeoutMs}ms waiting for: $name")
            }
            sleep(50)
        }
    }

    fun sleep(ms: Long) = try {
        Thread.sleep(ms)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
    }

    /**
     * Launches the wallet Activity with the given action/data/flags and PoC extras.
     * Waits until the launch is delivered, covering both outcomes: a new Activity
     * (createCount grows) or a relaunch into the existing task (onNewIntent logged).
     */
    fun launchWallet(
        mode: String? = null,
        action: String = Intent.ACTION_MAIN,
        data: Uri? = null,
        autoLockSeconds: Long? = null,
        flags: Int = Intent.FLAG_ACTIVITY_NEW_TASK,
        wait: Boolean = true,
    ): Intent {
        val app = app()
        val createsBefore = app.activityCreateCount
        val newIntentsBefore = app.diagnostics.snapshot().count { it.contains("onNewIntent") }
        val intent = Intent(action).setComponent(ComponentName(PKG, "$PKG.MainActivity"))
        if (Intent.ACTION_MAIN == action) {
            intent.addCategory(Intent.CATEGORY_LAUNCHER)
        }
        data?.let { intent.data = it }
        mode?.let { intent.putExtra(PocMode.EXTRA_MODE, it) }
        autoLockSeconds?.let { intent.putExtra(PocMode.EXTRA_AUTO_LOCK_SECONDS, it) }
        intent.flags = intent.flags or flags
        InstrumentationRegistry.getInstrumentation().targetContext.startActivity(intent)
        if (wait) {
            waitUntil("wallet launch delivered (create or onNewIntent)") {
                app.activityCreateCount > createsBefore ||
                    app.diagnostics.snapshot().count { it.contains("onNewIntent") } > newIntentsBefore
            }
            // Let the main looper (and with it the first composition) settle before the
            // test injects input; bounded, not a fixed guess.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
        return intent
    }

    /** VIEW handover exactly like AI Connect's handOverAddress(), minus the intent:// wrapper. */
    fun handoverData(sessionId: String, url: String = "https://site.example"): Uri =
        Uri.parse("lifecyclepoc://open?session=$sessionId&url=$url")

    fun pressBack() = uiDevice().pressBack()

    fun pressHome() = uiDevice().pressHome()

    /** Dispatch AndroidX events on the main thread without changing device settings. */
    fun dispatchPredictiveBack(event: String, progress: Float = 0f) {
        val activity = currentActivity() ?: error("No live MainActivity")
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val dispatcher = activity.onBackPressedDispatcher
            val backEvent = androidx.activity.BackEventCompat(
                touchX = 0f,
                touchY = 100f,
                progress = progress,
                swipeEdge = androidx.activity.BackEventCompat.EDGE_LEFT,
            )
            when (event) {
                "started" -> dispatcher.dispatchOnBackStarted(backEvent)
                "progressed" -> dispatcher.dispatchOnBackProgressed(backEvent)
                "cancelled" -> dispatcher.dispatchOnBackCancelled()
                "committed" -> dispatcher.onBackPressed()
                else -> error("Unknown predictive Back event: $event")
            }
        }
    }

    /** How many diagnostic lines contain [needle]; lets tests count repeats, not just presence. */
    fun countOccurrences(needle: String): Int =
        app().diagnostics.snapshot().count { it.contains(needle) }
}
