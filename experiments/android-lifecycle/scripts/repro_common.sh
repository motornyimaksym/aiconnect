# Sourced by both entry-point reproductions. Use a dedicated test emulator.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
MODE="${1:-broken_ownership}"
case "$MODE" in
    broken_ownership|navigation_fix|ownership_fix|combined) ;;
    *) echo "Unknown mode: $MODE" >&2; exit 2 ;;
esac
OUT="${OUT_DIR:-captures/$(basename "$0" .sh)/$MODE}"
mkdir -p "$OUT"
PKG=app.tensorpass.lifecyclepoc
adb install -r -t app/build/outputs/apk/debug/app-debug.apk >/dev/null
adb shell am force-stop "$PKG"
adb shell am broadcast --include-stopped-packages -n "$PKG/.debug.DebugReceiver" \
    -a "$PKG.SET_MODE" --es mode "$MODE" >/dev/null

tap_launcher() {
    adb shell input keyevent KEYCODE_HOME
    sleep 2
    for attempt in home drawer; do
        if [[ $attempt == drawer ]]; then
            read -r w h <<<"$(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //;s/x/ /')"
            adb shell input swipe "$((w/2))" "$((h*4/5))" "$((w/2))" "$((h/5))" 350
            sleep 1
        fi
        # Keep other apps' labels out of the captured evidence.
        if point=$(adb exec-out uiautomator dump /dev/tty | python3 -c '
import sys, re, xml.etree.ElementTree as ET
xml = sys.stdin.read().split("</hierarchy>")[0]
for node in ET.fromstring(xml + "</hierarchy>").iter("node"):
    if "Lifecycle POC" in (node.get("text"), node.get("content-desc")):
        x,y,r,b = map(int,re.findall(r"\d+",node.get("bounds")))
        print((x+r)//2,(y+b)//2)
        break
else: sys.exit(1)'); then
            read -r x y <<<"$point"
            adb shell input tap "$x" "$y"
            sleep 2
            adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | grep -F "$PKG"
            return
        fi
    done
    echo "Place Lifecycle POC on the first home screen. Shell launch cannot substitute for Home." >&2
    exit 1
}

dump_task() {
    adb shell dumpsys activity activities | awk '
        /\* Task\{/ { wallet = index($0, "app.tensorpass.lifecyclepoc") }
        wallet && /Task\{|Hist  #0|rootOfTask|Intent \{|launchedFrom|state=|finishing=|mActivityComponent/ {
            print
            found = 1
        }
        END { if (!found) print "No matching task records" }
    '
}

dump_ring() {
    local pid
    pid=$(adb shell pidof "$PKG" | tr -d '\r')
    adb shell am broadcast -n "$PKG/.debug.DebugReceiver" -a "$PKG.DUMP_DIAGNOSTICS" >/dev/null
    adb logcat -d --pid="$pid" -s TP-Diagnostics:I | grep TP-Diagnostics
}
