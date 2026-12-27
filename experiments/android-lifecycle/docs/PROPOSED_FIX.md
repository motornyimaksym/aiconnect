# Candidate changes for maintainers

First reproduce on the affected build and identify the component ending sessions.
Keep the SDK unchanged unless evidence points to a handover defect there.

## Navigation only

In the existing Back dispatcher, offer in-app navigation and overlays first.
Cancel pending approval according to wallet policy. At the wallet navigation root
with active external sessions, a task root and single-window mode, try
`moveTaskToBack(false)`. The experiment finishes on failure. Validate this fallback
against the actual navigation stack before adoption. Otherwise delegate Back.
The PoC has a Settings screen and no WebView. Test real WebView history, dialogs,
multi-window and predictive gestures before rollout.

## Ownership only

If Activity teardown owns a connection, move the minimal state and jobs to a
process-lifetime owner without Activity references. Keep the same absolute
elapsedRealtime deadline across UI changes. Check expiry before privileged use
and on resume in production. A suspended polling coroutine alone cannot enforce
an exact wall-clock cutoff. Lock clears sessions, streams and pending approval.
A fresh process starts locked with no sessions. Never persist unlock material.

## Decision

Navigation alone preserves the reported flow in this PoC. Ownership alone also
covers rotation and recreation but permits the task to finish. Combine them only
if both task retention and session continuity are required. Process scope can
extend access after deliberate dismissal, so review Recents removal, explicit
exit, background execution and revocation separately. Avoid global launch-mode
changes or services solely to keep the process alive. Compare each change against
the baseline on affected hardware and roll back if lock timing or ordinary Back
regresses. The mode selector is an experiment control only.
