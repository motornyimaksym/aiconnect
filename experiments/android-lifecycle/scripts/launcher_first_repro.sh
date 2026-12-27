#!/usr/bin/env bash
# Launcher-first reproduction: the task root is created by a real tap on the
# launcher icon (MAIN + CATEGORY_LAUNCHER from the home process), which is what
# makes ActivityClientController.shouldMoveTaskToBack() pass its gate.
#
# Usage: scripts/launcher_first_repro.sh [broken_ownership|navigation_fix|ownership_fix|combined]
source "$(dirname "$0")/repro_common.sh"

# Launcher-first: tap the real icon so the launch source is the home process.
tap_launcher

adb shell am broadcast -n "$PKG/.debug.DebugReceiver" -a "$PKG.UNLOCK" >/dev/null
sleep 1

echo "== task state after launcher-first launch =="
dump_task | tee "$OUT/launcher_first_task.txt"

adb shell input keyevent KEYCODE_BACK
sleep 2

echo "== task state after Back =="
dump_task | tee "$OUT/launcher_first_after_back.txt"

echo "== diagnostics ring =="
dump_ring | tee "$OUT/launcher_first_diagnostics.txt"

echo
echo "Capture written to $OUT"
