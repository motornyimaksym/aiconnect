package app.tensorpass.lifecyclepoc

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import app.tensorpass.lifecyclepoc.session.EndReason

/**
 * Session ownership across lifecycle events: Home, configuration change, Settings
 * navigation and explicit recreation. TC04 and TC16 run in all four modes so the matrix
 * shows exactly what each fix covers.
 */
class OwnershipLifecycleTest : PocTestBase() {

    private fun launchWithTwoSessions(mode: String) {
        Poc.launchWallet(mode = mode)
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-a", "https://a.example")
        runtime.startSession("site-b", "https://b.example")
        runtime.unlock()
        assertEquals(2, runtime.sessions.value.size)
    }

    @Test
    fun tc03_home_keepsSessionsAndProcess() {
        launchWithTwoSessions("ownership_fix")
        val activity = Poc.currentActivity()!!
        val pidAtStart = android.os.Process.myPid()

        Poc.pressHome()
        Poc.waitUntil("activity stopped after Home") { Poc.app().diagnostics.contains("event=ON_STOP") }

        // The process and the sessions follow the Home policy: nothing is torn down.
        assertEquals(pidAtStart, android.os.Process.myPid())
        assertFalse(activity.isFinishing)
        assertEquals(2, Poc.activeRuntime().sessions.value.size)
        assertFalse(Poc.activeRuntime().walletLocked.value)

        // Returning brings the same instance and the same state back.
        Poc.launchWallet(action = android.content.Intent.ACTION_MAIN)
        Poc.waitUntil("relaunch delivered onNewIntent") { Poc.app().diagnostics.contains("onNewIntent") }
        assertSame(activity, Poc.currentActivity())
        assertEquals(2, Poc.activeRuntime().sessions.value.size)
    }

    @Test
    fun tc04_rotation_activityModes_loseSessions() {
        for (mode in listOf("broken_ownership", "navigation_fix")) {
            launchWithTwoSessions(mode)
            val first = Poc.currentActivity()!!
            val createsAtStart = Poc.app().activityCreateCount

            rotateDevice()

            val second = awaitNewInstance(first, createsAtStart)
            assertEquals("the recreated Activity gets a fresh, empty Activity-scoped runtime", 0, second.activeRuntime.sessions.value.size)
            assertTrue(Poc.app().diagnostics.contains("sessions discarded with instance"))
            second.finishAndRemoveTask()
            Poc.waitUntil("task removed") { Poc.app().currentActivity?.get() == null }
            Poc.app().diagnostics.clear()
        }
    }

    @Test
    fun tc04_rotation_applicationModes_preserveSessions() {
        for (mode in listOf("ownership_fix", "combined")) {
            launchWithTwoSessions(mode)
            val first = Poc.currentActivity()!!
            val createsAtStart = Poc.app().activityCreateCount

            rotateDevice()

            val second = awaitNewInstance(first, createsAtStart)
            assertEquals("mode $mode must preserve sessions across rotation", 2, second.activeRuntime.sessions.value.size)
            assertFalse("mode $mode must stay unlocked", second.activeRuntime.walletLocked.value)
            // Back to a clean state for the next iteration.
            Poc.currentActivity()!!.finishAndRemoveTask()
            Poc.waitUntil("task removed") { Poc.app().currentActivity?.get() == null }
            Poc.app().appRuntime.resetForTesting()
            Poc.app().diagnostics.clear()
        }
    }

    @Test
    fun tc05_settingsBack_popsScreenWithoutBackgrounding() {
        launchWithTwoSessions("navigation_fix")
        val activity = Poc.currentActivity()!!

        activity.screenModel.openSettings()
        assertTrue(activity.screenModel.showSettings.value)

        Poc.pressBack()
        Poc.waitUntil("settings popped") { !activity.screenModel.showSettings.value }
        Poc.waitUntil("back logged the pop") { Poc.app().diagnostics.contains("popped in-app navigation") }

        assertFalse("Settings Back must not finish the task", activity.isFinishing)
        assertFalse("Settings Back must not background the task", Poc.app().diagnostics.contains("task moved to background"))
        assertEquals(2, Poc.activeRuntime().sessions.value.size)
    }

    @Test
    fun tc16_recreate_activityModes_loseSessions() {
        for (mode in listOf("broken_ownership", "navigation_fix")) {
            launchWithTwoSessions(mode)
            val first = Poc.currentActivity()!!
            val createsAtStart = Poc.app().activityCreateCount

            // Activity.recreate() must be called from the main thread (AOSP Activity.java:7289).
            InstrumentationRegistry.getInstrumentation().runOnMainSync { first.recreate() }

            val second = awaitNewInstance(first, createsAtStart)
            assertEquals("the recreated Activity gets a fresh, empty Activity-scoped runtime", 0, second.activeRuntime.sessions.value.size)
            assertEquals(EndReason.ACTIVITY_DESTROYED, first.activeRuntime.lastEndReason.value)
            second.finishAndRemoveTask()
            Poc.waitUntil("task removed") { Poc.app().currentActivity?.get() == null }
            Poc.app().diagnostics.clear()
        }
    }

    @Test
    fun tc16_recreate_applicationModes_preserveSessions() {
        for (mode in listOf("ownership_fix", "combined")) {
            launchWithTwoSessions(mode)
            val first = Poc.currentActivity()!!
            val createsAtStart = Poc.app().activityCreateCount

            InstrumentationRegistry.getInstrumentation().runOnMainSync { first.recreate() }

            val second = awaitNewInstance(first, createsAtStart)
            assertNotSame(first, second)
            assertEquals("mode $mode must preserve sessions across recreation", 2, second.activeRuntime.sessions.value.size)
            assertFalse(second.activeRuntime.walletLocked.value)
            Poc.currentActivity()!!.finishAndRemoveTask()
            Poc.waitUntil("task removed") { Poc.app().currentActivity?.get() == null }
            Poc.app().appRuntime.resetForTesting()
            Poc.app().diagnostics.clear()
        }
    }

    // ---- helpers ---------------------------------------------------------------

    /**
     * Triggers a real configuration change. The emulator honors sensor rotation; if the
     * platform does not rotate, the test fails loudly instead of silently passing.
     */
    private fun rotateDevice() {
        Poc.uiDevice().setOrientationRight()
        Poc.sleep(400)
        Poc.uiDevice().setOrientationNatural()
    }

    private fun awaitNewInstance(first: MainActivity, createsAtStart: Int): MainActivity {
        Poc.waitUntil("a new Activity instance was created", timeoutMs = 20_000) {
            Poc.app().activityCreateCount > createsAtStart && Poc.currentActivity()?.let { it !== first } == true
        }
        val second = Poc.currentActivity()!!
        assertNotSame("the Activity must have been recreated", first, second)
        return second
    }
}
