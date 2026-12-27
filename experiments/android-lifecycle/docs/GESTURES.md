# System Back verification

Instrumentation TC06 dispatches AndroidX predictive start, progress and commit.
TC20 dispatches start, progress and cancellation, checking callback receipt and
unchanged session state. TC07 injects a Back key. These tests do not exercise
SystemUI gesture recognition or prove a particular navigation-bar setting.
They leave device settings unchanged.

## Manual system check

1. Install the PoC. Launch the navigation fix with the following commands, then
   start and unlock an external session. Record the session and Activity instance
   from diagnostics.

   ```sh
   adb shell am force-stop app.tensorpass.lifecyclepoc
   adb shell am start -n app.tensorpass.lifecyclepoc/.MainActivity --es mode navigation_fix
   ```
2. In Android Settings, select gesture navigation. Return to the PoC. Drag from
   either screen edge inward, then release to commit Back. Confirm the task goes
   to the background. Reopen it from Recents and confirm the same session remains.
3. Repeat the edge drag, then retreat to the edge before releasing. Confirm the
   screen and session remain unchanged. Repeat on the other edge.
4. In Android Settings, select three-button navigation. Tap the actual Back
   button at the root. Confirm backgrounding and session preservation on return.
5. Open a pushed screen or overlay and repeat Back. Confirm it dismisses or
   navigates as appropriate. Restore the device's original navigation setting.

Record device, Android version, navigation mode and observed results. Synthetic
swipes may not be claimed by SystemUI on emulators. Use physical touch for this
check; a key injection cannot verify edge recognition.
