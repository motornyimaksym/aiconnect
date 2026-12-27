package app.tensorpass.lifecyclepoc.navigation

/**
 * Everything the root Back decision needs, gathered by the Activity. Pure data so the
 * whole policy is unit-testable without an Activity.
 */
data class RootBackState(
    /** True when the app shows its root screen (no in-app navigation pushed). */
    val atNavigationRoot: Boolean,
    /** True when at least one external session is authorized and not terminated. */
    val hasActiveExternalSessions: Boolean,
    /** True while a website approval waits for the visitor. */
    val hasPendingApproval: Boolean,
    /** True while a dialog, bottom sheet or other overlay covers the screen. */
    val hasVisibleOverlay: Boolean,
    /** True when the in-app navigation stack can pop. */
    val canNavigateBackInApp: Boolean,
    /** True when an embedded WebView has browser history (false in this PoC; kept for parity with the proposed fix). */
    val canWebViewNavigateBack: Boolean,
    /** [android.app.Activity.isTaskRoot]. */
    val isTaskRoot: Boolean,
    /** [android.app.Activity.isInMultiWindowMode]. */
    val inMultiWindow: Boolean,
)

sealed interface RootBackDecision {
    /** Move this app's own task to the background, like Home does. */
    data object MoveTaskToBack : RootBackDecision

    /** moveTaskToBack returned false; finish is the fallback. */
    data object FallbackFinish : RootBackDecision

    /** Cancel the pending approval and stay in the foreground (TC15 policy). */
    data object CancelPendingApproval : RootBackDecision

    /** Not this handler's business: in-app navigation, overlay, or the platform default. */
    data object DefaultBack : RootBackDecision
}

/**
 * The minimal navigation correction for issue #1463.
 *
 * The platform finishes the root Activity of a task whose root was launched from an
 * external source (Chrome's ACTION_VIEW handover), because Android 14+ only moves a task
 * to the back when the root's launch source is HOME and its base intent is a
 * MAIN/LAUNCHER intent (ActivityClientController.shouldMoveTaskToBack). That check is
 * irreversible: ActivityRecord.mLaunchSourceType is final and is set once at creation, so
 * reopening through the launcher icon cannot repair it. The app therefore performs the
 * backgrounding itself, under the same conditions the report proposes.
 */
object RootBackPolicy {

    fun decide(state: RootBackState): RootBackDecision = when {
        // Overlays and navigation own Back first: a dialog must be dismissable, the
        // in-app stack must pop, WebView history must be walkable.
        state.hasVisibleOverlay || state.canNavigateBackInApp || state.canWebViewNavigateBack ->
            RootBackDecision.DefaultBack

        // A pending approval is answered by cancelling it, not by leaving the task.
        state.hasPendingApproval -> RootBackDecision.CancelPendingApproval

        // The reported case: root screen, external sessions alive, this Activity is the
        // task root, single-window. Move our own task to the background.
        state.atNavigationRoot &&
            state.hasActiveExternalSessions &&
            state.isTaskRoot &&
            !state.inMultiWindow -> RootBackDecision.MoveTaskToBack

        // No sessions (or a case we must not touch): ordinary system navigation.
        else -> RootBackDecision.DefaultBack
    }
}

/**
 * Executes a [RootBackDecision]. [moveTaskToBack] and [finish] are injected so TC19 can
 * simulate moveTaskToBack(false) returning false and verify the fallback.
 */
class RootBackHandler(
    private val moveTaskToBack: () -> Boolean,
    private val finish: () -> Unit,
    private val cancelApproval: () -> Unit,
) {

    fun handle(state: RootBackState): RootBackDecision = when (val decision = RootBackPolicy.decide(state)) {
        RootBackDecision.MoveTaskToBack -> {
            // nonRoot=false: only moves when this Activity is the task root, so a task
            // that belongs to another app's flow is never backgrounded by accident.
            if (moveTaskToBack()) {
                RootBackDecision.MoveTaskToBack
            } else {
                finish()
                RootBackDecision.FallbackFinish
            }
        }

        RootBackDecision.CancelPendingApproval -> {
            cancelApproval()
            decision
        }

        RootBackDecision.DefaultBack,
        RootBackDecision.FallbackFinish,
        -> decision
    }
}
