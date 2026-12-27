package app.tensorpass.lifecyclepoc

import android.content.Intent
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task-level Back behavior, driven by real key events through UiAutomator (not by calling
 * lifecycle callbacks directly). The regression pair for the reported defect is
 * [tc02_browserFirst_activityOwner_losesSessionOnDestruction] vs [tc02_browserFirst_fixedMode_preservesSession].
 */
class BrowserFirstBackTest : PocTestBase() {

    private fun establishHandoverSession(mode: String) {
        // Browser-first: the task root is created by the ACTION_VIEW handover.
        Poc.launchWallet(mode = mode, action = Intent.ACTION_VIEW, data = Poc.handoverData("site-chrome"))
        val runtime = Poc.activeRuntime()
        runtime.unlock()
        assertEquals(1, runtime.sessions.value.size)
    }

    @Test
    fun recreationDoesNotReplayEndedHandover() {
        establishHandoverSession("combined")
        val first = Poc.currentActivity()!!
        first.activeRuntime.lock(app.tensorpass.lifecyclepoc.session.EndReason.EXPLICIT_LOCK)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync {
            first.recreate()
        }
        Poc.waitUntil("replacement Activity") {
            Poc.currentActivity()?.let { it !== first } == true
        }
        assertTrue(Poc.activeRuntime().walletLocked.value)
        assertTrue(Poc.activeRuntime().sessions.value.isEmpty())
    }

    @Test
    fun tc01_launcherFirst_fixedMode_preservesSession() {
        // Launcher-first: root created by MAIN + CATEGORY_LAUNCHER.
        Poc.launchWallet(mode = "navigation_fix")
        val activity = Poc.currentActivity()!!
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-launcher")
        runtime.unlock()

        Poc.pressBack()

        Poc.waitUntil("root back moved the task to the background") {
            Poc.app().diagnostics.contains("task moved to background")
        }
        assertFalse("Back at the root must not finish the task", activity.isFinishing)
        assertEquals(1, Poc.activeRuntime().sessions.value.size)
        assertEquals("site-launcher", Poc.activeRuntime().sessions.value.single().id)
    }

    @Test
    fun tc02_browserFirst_fixedMode_preservesSession() {
        establishHandoverSession("navigation_fix")
        val activity = Poc.currentActivity()!!
        val taskAtLaunch = activity.taskId

        // Home, then reopen through the launcher icon path (MAIN). singleTop reuses the task.
        Poc.pressHome()
        Poc.waitUntil("activity stopped after Home") { Poc.app().diagnostics.contains("event=ON_STOP") }
        Poc.launchWallet(action = Intent.ACTION_MAIN)
        Poc.waitUntil("relaunch delivered onNewIntent into the same task") {
            Poc.app().diagnostics.contains("onNewIntent")
        }

        val relaunched = Poc.currentActivity()!!
        assertEquals("launcher relaunch must reuse the same task", taskAtLaunch, relaunched.taskId)
        assertEquals("singleTop must reuse the same Activity instance", activity, relaunched)

        // The reported action: one Back press from the Wallet root.
        Poc.pressBack()
        Poc.waitUntil("root back moved the browser-first task to the background") {
            Poc.app().diagnostics.contains("task moved to background")
        }

        assertFalse("the fix must keep the Activity alive", relaunched.isFinishing)
        assertEquals(1, Poc.activeRuntime().sessions.value.size)
        assertEquals("site-chrome", Poc.activeRuntime().sessions.value.single().id)
        assertFalse("the wallet must stay unlocked", Poc.activeRuntime().walletLocked.value)
    }

    private fun verifyPlatformBackAndDestroy(activity: MainActivity) {
        val stops = Poc.countOccurrences("event=ON_STOP")
        Poc.pressBack()
        if (Build.VERSION.SDK_INT in 31..33) {
            // In the older AOSP controls, Back keeps this singleTop task alive.
            // Require a new stop after the launcher relaunch, not the prior Home stop.
            Poc.waitUntil("platform backgrounds task after Back") {
                Poc.countOccurrences("event=ON_STOP") > stops
            }
            assertSame(activity, Poc.currentActivity())
            assertFalse(activity.isFinishing)
            assertFalse(activity.activeRuntime.walletLocked.value)
            assertEquals("site-chrome", activity.activeRuntime.sessions.value.single().id)
            // Isolate ownership from platform behavior. This is a separate stimulus.
            InstrumentationRegistry.getInstrumentation().runOnMainSync { activity.finish() }
        }
        Poc.waitUntil("Activity destruction completed") { Poc.currentActivity() == null }
        assertTrue(activity.isFinishing)
        assertFalse(Poc.app().diagnostics.contains("task moved to background"))
    }

    @Test
    fun tc02_browserFirst_activityOwner_losesSessionOnDestruction() {
        // The regression that exposes the defect: same browser-first flow, no fix, and the
        // Activity-bound owner tears the session down with the finished Activity.
        establishHandoverSession("broken_ownership")
        val activity = Poc.currentActivity()!!

        Poc.pressHome()
        Poc.waitUntil("activity stopped after Home") { Poc.app().diagnostics.contains("event=ON_STOP") }
        Poc.launchWallet(action = Intent.ACTION_MAIN)
        Poc.waitUntil("relaunch delivered onNewIntent") { Poc.app().diagnostics.contains("onNewIntent") }

        verifyPlatformBackAndDestroy(activity)

        // The Activity-owned runtime locked everything as it was destroyed.
        val deadRuntime = activity.activeRuntime
        assertEquals(0, deadRuntime.sessions.value.size)
        assertEquals(app.tensorpass.lifecyclepoc.session.EndReason.ACTIVITY_DESTROYED, deadRuntime.lastEndReason.value)
        assertTrue("the wallet is locked after the destroy", deadRuntime.walletLocked.value)
    }

    @Test
    fun browserFirst_ownershipOnly_survivesDestruction() {
        establishHandoverSession("ownership_fix")
        val activity = Poc.currentActivity()!!
        val runtime = activity.activeRuntime
        Poc.pressHome()
        Poc.waitUntil("activity stopped") { Poc.app().diagnostics.contains("event=ON_STOP") }
        Poc.launchWallet(action = Intent.ACTION_MAIN)
        Poc.waitUntil("launcher intent delivered") { Poc.app().diagnostics.contains("onNewIntent") }
        verifyPlatformBackAndDestroy(activity)
        assertEquals(1, runtime.sessions.value.size)
        assertEquals("site-chrome", runtime.sessions.value.single().id)
        assertFalse(runtime.walletLocked.value)
    }

    @Test
    fun browserFirst_combined_backgroundsAndPreserves() {
        establishHandoverSession("combined")
        val activity = Poc.currentActivity()!!
        Poc.pressHome()
        Poc.waitUntil("activity stopped") { Poc.app().diagnostics.contains("event=ON_STOP") }
        Poc.launchWallet(action = Intent.ACTION_MAIN)
        Poc.waitUntil("launcher intent delivered") { Poc.app().diagnostics.contains("onNewIntent") }
        Poc.pressBack()
        Poc.waitUntil("custom Back backgrounds task") {
            Poc.app().diagnostics.contains("task moved to background")
        }
        assertFalse(activity.isFinishing)
        assertEquals("site-chrome", Poc.activeRuntime().sessions.value.single().id)
    }

    @Test
    fun tc08_multipleSessions_bothPreserved() {
        Poc.launchWallet(mode = "navigation_fix")
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a", "https://a.example")
        runtime.startSession("site-b", "https://b.example")
        runtime.unlock()
        assertEquals(2, runtime.sessions.value.size)

        Poc.pressBack()
        Poc.waitUntil("root back moved the task to the background") {
            Poc.app().diagnostics.contains("task moved to background")
        }

        val after = Poc.activeRuntime().sessions.value.map { it.id }.sorted()
        assertEquals(listOf("site-a", "site-b"), after)
        assertTrue(Poc.activeRuntime().sessions.value.all { it.authorized })
    }

    @Test
    fun tc14_repeatedBack_noDuplicateTasksOrTermination() {
        Poc.launchWallet(mode = "navigation_fix")
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a")
        runtime.unlock()
        val taskAtStart = Poc.currentActivity()!!.taskId
        val createsAtStart = Poc.app().activityCreateCount

        // Three rapid Back presses. The first backgrounds the task; the rest must not spawn
        // tasks, duplicate callbacks, or terminate the session.
        Poc.pressBack()
        Poc.waitUntil("first Back backgrounded the task") {
            Poc.app().diagnostics.contains("task moved to background")
        }
        Poc.pressBack()
        Poc.pressBack()
        Poc.sleep(300)

        assertEquals("no new Activity may be created by repeated Back", createsAtStart, Poc.app().activityCreateCount)
        assertEquals(1, Poc.activeRuntime().sessions.value.size)
        // Reopening must land in the same single task.
        Poc.launchWallet(action = Intent.ACTION_MAIN)
        Poc.waitUntil("relaunch delivered") { Poc.app().diagnostics.contains("onNewIntent") }
        assertEquals(taskAtStart, Poc.currentActivity()!!.taskId)
        assertEquals(1, Poc.activeRuntime().sessions.value.size)
    }

    @Test
    fun tc17_noActiveSession_keepsOrdinaryNavigation() {
        Poc.launchWallet(mode = "navigation_fix")
        assertTrue(Poc.activeRuntime().sessions.value.isEmpty())
        Poc.pressBack()

        // Android may stop or finish the root. The app must delegate either way.
        Poc.waitUntil("delegated Back leaves the foreground") {
            Poc.app().diagnostics.contains("default back: delegate") &&
                Poc.app().diagnostics.contains("event=ON_STOP")
        }
        assertFalse(Poc.app().diagnostics.contains("task moved to background"))
    }
}
