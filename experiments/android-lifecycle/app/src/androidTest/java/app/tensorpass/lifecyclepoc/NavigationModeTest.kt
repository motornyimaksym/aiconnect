package app.tensorpass.lifecyclepoc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TC06 and TC20 exercise the AndroidX predictive Back dispatcher directly.
 * TC07 exercises the device's Back key. System gesture recognition and actual
 * navigation-bar mode require the manual checks in docs/GESTURES.md.
 */
class NavigationModeTest : PocTestBase() {

    private fun launchWithSession() {
        Poc.launchWallet(mode = "navigation_fix")
        val runtime = Poc.activeRuntime()
        runtime.startSession("site-gesture")
        runtime.unlock()
    }

    private fun assertEventReceived(event: String, previousCount: Int) {
        val needle = "predictive back: $event"
        Poc.waitUntil("AndroidX $event callback received") {
            Poc.countOccurrences(needle) > previousCount
        }
    }

    @Test
    fun tc07_backKey_movesTaskToBackground() {
        launchWithSession()
        val activity = Poc.currentActivity()!!
        val before = Poc.countOccurrences("root back: task moved to background")
        Poc.pressBack()
        Poc.waitUntil("Back key backgrounded task") {
            Poc.countOccurrences("root back: task moved to background") > before
        }
        assertFalse(activity.isFinishing)
        assertEquals(1, Poc.activeRuntime().sessions.value.size)
    }

    @Test
    fun tc06_predictiveCommit_movesTaskToBackground() {
        launchWithSession()
        val activity = Poc.currentActivity()!!
        val started = Poc.countOccurrences("predictive back: started")
        val progressed = Poc.countOccurrences("predictive back: progressed")
        val backs = Poc.countOccurrences("root back: task moved to background")
        Poc.dispatchPredictiveBack("started")
        assertEventReceived("started", started)
        Poc.dispatchPredictiveBack("progressed", 0.6f)
        assertEventReceived("progressed", progressed)
        assertEquals(backs, Poc.countOccurrences("root back: task moved to background"))
        Poc.dispatchPredictiveBack("committed")
        Poc.waitUntil("Predictive Back committed") {
            Poc.countOccurrences("root back: task moved to background") > backs
        }
        assertFalse(activity.isFinishing)
        assertEquals(1, Poc.activeRuntime().sessions.value.size)
    }

    @Test
    fun tc20_cancelledPredictiveBack_keepsScreenAndSessions() {
        launchWithSession()
        val activity = Poc.currentActivity()!!
        val started = Poc.countOccurrences("predictive back: started")
        val progressed = Poc.countOccurrences("predictive back: progressed")
        val cancelled = Poc.countOccurrences("predictive back: cancelled")
        val backs = Poc.countOccurrences("root back:")
        Poc.dispatchPredictiveBack("started")
        assertEventReceived("started", started)
        Poc.dispatchPredictiveBack("progressed", 0.4f)
        assertEventReceived("progressed", progressed)
        Poc.dispatchPredictiveBack("cancelled")
        assertEventReceived("cancelled", cancelled)
        assertTrue(!activity.isFinishing)
        assertEquals(1, Poc.activeRuntime().sessions.value.size)
        assertFalse(Poc.activeRuntime().walletLocked.value)
        assertEquals(backs, Poc.countOccurrences("root back:"))
        Poc.pressBack()
        Poc.waitUntil("Back works after cancellation") {
            Poc.countOccurrences("root back:") > backs
        }
    }
}
