#!/usr/bin/env bash
# Build the debug APK first. Requires one connected device and adb shell DUMP permission.
# Setup and observation use a debug-only, permission-protected receiver. No reinstall,
# instrumentation, force-stop or state reset occurs between setup and observation.
set -euo pipefail
cd "$(dirname "$0")/.."

PKG=app.tensorpass.lifecyclepoc
APK=app/build/outputs/apk/debug/app-debug.apk

broadcast() {
    adb shell am broadcast -f 0x20 -n "$PKG/.debug.DebugReceiver" -a "$PKG.$1" | tr -d '\r'
}

fail() {
    echo "TC11 FAIL: $*" >&2
    exit 1
}

adb install -r -t "$APK" >/dev/null
# Begin with no foreground Activity or instrumentation holding the process alive.
adb shell am force-stop "$PKG"
SETUP=$(broadcast PROCESS_DEATH_SETUP)
echo "$SETUP"
BEFORE=$(printf '%s\n' "$SETUP" | sed -n 's/.*data="pid=\([0-9]*\) locked=false sessions=1 deadline=[0-9]*".*/\1/p')
[ -n "$BEFORE" ] || fail "setup did not report an unlocked session"
LIVE=$(adb shell pidof "$PKG" | tr -d '\r' || true)
[ "$LIVE" = "$BEFORE" ] || fail "setup PID $BEFORE is not alive (pidof: $LIVE)"

# am kill only kills background processes safe to kill. Wait for cached eligibility.
for attempt in $(seq 1 30); do
    adb shell am kill "$PKG"
    LIVE=$(adb shell pidof "$PKG" | tr -d '\r' || true)
    [ -n "$LIVE" ] || break
    sleep 1
done
[ -z "$LIVE" ] || fail "process remained alive after am kill"

# Receiver starts a new process and only reads state.
STATE=$(broadcast PROCESS_DEATH_STATE)
echo "$STATE"
AFTER=$(printf '%s\n' "$STATE" | sed -n 's/.*data="pid=\([0-9]*\) locked=true sessions=0 deadline=none".*/\1/p')
[ -n "$AFTER" ] || fail "fresh process did not report locked, empty state"
[ "$BEFORE" != "$AFTER" ] || fail "PID unchanged after process death"
echo "TC11 PASS: $BEFORE died; $AFTER started locked with no sessions or deadline"
