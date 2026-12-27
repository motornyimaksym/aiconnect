package app.tensorpass.lifecyclepoc.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TC19 and the full decision matrix, with no Android framework involved.
 */
class RootBackPolicyTest {

    private fun baseState(
        atNavigationRoot: Boolean = true,
        hasActiveExternalSessions: Boolean = true,
        hasPendingApproval: Boolean = false,
        hasVisibleOverlay: Boolean = false,
        canNavigateBackInApp: Boolean = false,
        canWebViewNavigateBack: Boolean = false,
        isTaskRoot: Boolean = true,
        inMultiWindow: Boolean = false,
    ) = RootBackState(
        atNavigationRoot = atNavigationRoot,
        hasActiveExternalSessions = hasActiveExternalSessions,
        hasPendingApproval = hasPendingApproval,
        hasVisibleOverlay = hasVisibleOverlay,
        canNavigateBackInApp = canNavigateBackInApp,
        canWebViewNavigateBack = canWebViewNavigateBack,
        isTaskRoot = isTaskRoot,
        inMultiWindow = inMultiWindow,
    )

    @Test
    fun `root with active sessions and task root moves the task to the back`() {
        assertEquals(RootBackDecision.MoveTaskToBack, RootBackPolicy.decide(baseState()))
    }

    @Test
    fun `no active sessions keeps ordinary system navigation`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(baseState(hasActiveExternalSessions = false)),
        )
    }

    @Test
    fun `not at the navigation root keeps ordinary navigation`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(baseState(atNavigationRoot = false)),
        )
    }

    @Test
    fun `a visible overlay is dismissed, not backgrounded`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(baseState(hasVisibleOverlay = true)),
        )
    }

    @Test
    fun `in-app navigation pops before any task decision`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(baseState(canNavigateBackInApp = true)),
        )
    }

    @Test
    fun `web view history is walked before any task decision`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(baseState(canWebViewNavigateBack = true)),
        )
    }

    @Test
    fun `a non-root activity never backgrounds the task`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(baseState(isTaskRoot = false)),
        )
    }

    @Test
    fun `multi-window does not background the task`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(baseState(inMultiWindow = true)),
        )
    }

    @Test
    fun `a pending approval is cancelled rather than backgrounding`() {
        assertEquals(
            RootBackDecision.CancelPendingApproval,
            RootBackPolicy.decide(baseState(hasPendingApproval = true)),
        )
    }

    @Test
    fun `navigation wins over a pending approval`() {
        assertEquals(
            RootBackDecision.DefaultBack,
            RootBackPolicy.decide(
                baseState(hasPendingApproval = true, canNavigateBackInApp = true),
            ),
        )
    }

    @Test
    fun `handler moves the task to the back when the platform call succeeds`() {
        var moved = false
        var finished = false
        var cancelled = false
        val handler = RootBackHandler(
            moveTaskToBack = { moved = true; true },
            finish = { finished = true },
            cancelApproval = { cancelled = true },
        )

        val outcome = handler.handle(baseState())

        assertEquals(RootBackDecision.MoveTaskToBack, outcome)
        assertTrue(moved)
        assertFalse(finished)
        assertFalse(cancelled)
    }

    @Test
    fun `TC19 handler falls back to finish when moveTaskToBack returns false`() {
        var moved = false
        var finished = false
        val handler = RootBackHandler(
            moveTaskToBack = { moved = true; false },
            finish = { finished = true },
            cancelApproval = { },
        )

        val outcome = handler.handle(baseState())

        assertEquals(RootBackDecision.FallbackFinish, outcome)
        assertTrue(moved)
        assertTrue("finish must be the fallback when backgrounding fails", finished)
    }

    @Test
    fun `handler cancels a pending approval through the injected callback`() {
        var cancelled = false
        var finished = false
        val handler = RootBackHandler(
            moveTaskToBack = { false },
            finish = { finished = true },
            cancelApproval = { cancelled = true },
        )

        val outcome = handler.handle(baseState(hasPendingApproval = true))

        assertEquals(RootBackDecision.CancelPendingApproval, outcome)
        assertTrue(cancelled)
        assertFalse(finished)
    }
}
