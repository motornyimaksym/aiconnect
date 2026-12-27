#!/usr/bin/env bash
# Browser-first reproduction: the task root is created by the ACTION_VIEW handover,
# exactly like AI Connect's handOverAddress() does from Chrome.
#
# Captures:
#   - the root ActivityRecord's Intent and launchedFrom* (the direct inputs of
#     ActivityClientController.shouldMoveTaskToBack on API 35)
#   - the task stack state after the launcher relaunch and after Back
#   - the app's own diagnostic ring (logcat tag TP-Diagnostics)
#
# Usage: scripts/browser_first_repro.sh [broken_ownership|navigation_fix|ownership_fix|combined]
source "$(dirname "$0")/repro_common.sh"

# 2. Browser-first: task root created by the VIEW handover. Single-quoted so the
#    device shell keeps the '&' inside the URI intact.
adb shell "am start -n $PKG/.MainActivity -a android.intent.action.VIEW -d 'lifecyclepoc://open?session=site-chrome&url=https://site.example' -f 0x10000000" >/dev/null
sleep 2

# 3. Unlock + start a session through the debug receiver (the wallet UI does the same).
adb shell am broadcast -n "$PKG/.debug.DebugReceiver" -a "$PKG.UNLOCK" >/dev/null
sleep 1

echo "== task state after browser-first launch =="
dump_task | tee "$OUT/browser_first_task.txt"

# 4. Home, then relaunch through the real launcher icon (HOME launch source,
#    MAIN + CATEGORY_LAUNCHER intent). The icon position is resolved from the
#    launcher's own UI dump so the script survives workspace layout changes.
tap_launcher

echo "== task state after launcher relaunch (singleTop reuse) =="
dump_task | tee "$OUT/after_relaunch_task.txt"

# 5. The reported action: one Back press from the wallet root.
adb shell input keyevent KEYCODE_BACK
sleep 2

echo "== task state after Back =="
dump_task | tee "$OUT/after_back_task.txt"

echo "== diagnostics ring =="
dump_ring | tee "$OUT/diagnostics_ring.txt"

echo
echo "Capture written to $OUT"
