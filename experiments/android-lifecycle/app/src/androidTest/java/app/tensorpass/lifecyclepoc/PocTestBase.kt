package app.tensorpass.lifecyclepoc

import org.junit.After
import org.junit.Before

/**
 * Base class that isolates tests from each other: every test starts from a finished task
 * and a pristine runtime, because the instrumentation process (and the app task stack)
 * survives across test methods.
 */
abstract class PocTestBase {

    @Before
    fun resetWorld() {
        val app = Poc.app()
        val live = app.currentActivity?.get()
        if (live != null && !live.isFinishing) {
            live.finishAndRemoveTask()
        }
        Poc.waitUntil("previous task removed", timeoutMs = 10_000) {
            app.currentActivity?.get() == null
        }
        app.appRuntime.resetForTesting()
        app.diagnostics.clear()
    }

    @After
    fun tearDown() {
        val app = Poc.app()
        val live = app.currentActivity?.get()
        if (live != null && !live.isFinishing) {
            live.finishAndRemoveTask()
        }
        Poc.waitUntil("task removed after test", timeoutMs = 10_000) {
            app.currentActivity?.get() == null
        }
        app.appRuntime.resetForTesting()
    }
}
