package app.tensorpass.lifecyclepoc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks the fresh runtime contract. The actual cross-process test is
 * scripts/process_death_check.sh, which drives the debug receiver and kills the
 * cached process without reinstalling or resetting it between observations.
 */
class ProcessDeathTest : PocTestBase() {

    @Test
    fun appOwnedRuntimeStartsLocked() {
        Poc.launchWallet(mode = "ownership_fix")
        val runtime = Poc.activeRuntime()
        assertSame(Poc.app().appRuntime, runtime)
        assertTrue(runtime.walletLocked.value)
        assertTrue(runtime.sessions.value.isEmpty())
        assertNull(runtime.autoLockDeadlineMs.value)
        assertFalse(Poc.app().diagnostics.contains("SESSION start"))
    }
}
