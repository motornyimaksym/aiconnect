package app.tensorpass.lifecyclepoc

import org.junit.Assert.assertEquals
import org.junit.Test

class PocModeTest {
    @Test
    fun independentAxes() {
        val expected = mapOf(
            PocMode.BROKEN_OWNERSHIP to (true to false),
            PocMode.NAVIGATION_FIX to (true to true),
            PocMode.OWNERSHIP_FIX to (false to false),
            PocMode.COMBINED to (false to true),
        )
        assertEquals(PocMode.entries.toSet(), expected.keys)
        expected.forEach { (mode, axes) ->
            assertEquals(axes, mode.ownsSessionsInActivity to mode.movesTaskToBackOnRootBack)
            assertEquals(mode, PocMode.fromName(mode.name.lowercase()))
        }
        assertEquals(PocMode.BROKEN_OWNERSHIP, PocMode.fromName(null))
    }
}
