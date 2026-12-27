# Lightweight emulator matrix

Use the SDK Manager's Android **default x86_64** system images for API 31,
33 and 34. The tests need neither Play Store nor Google APIs. These AVD names
are local conventions. Use an existing dedicated emulator if preferred.

| SDK | AVD |
| --- | --- |
| 31 | Luna_Min_API_31 |
| 33 | Luna_Min_API_33 |
| 34 | Luna_Min_API_34 |

Use one virtual CPU, 480×800 at 160 dpi, no cameras, audio, SD card, frame or
snapshots. Keep rotation support for TC04. The requested memory is 1024 MiB.
The emulator can raise its memory and data partition minima. Check
`hardware-qemu.ini` after boot and `du -sh` for host space actually allocated.
The host needs additional memory for graphics, the hypervisor and Gradle.
Boot one AVD at a time. A cold boot can take several minutes.

Build from the project root and use an unused even emulator port. Run on
dedicated test devices only. The following example selects API 34.

```bash
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
./gradlew --max-workers=2 assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
"$ANDROID_HOME/emulator/emulator" -avd Luna_Min_API_34 -port 5574 \
  -cores 1 -memory 1024 -no-window -no-audio -no-snapshot -no-boot-anim \
  -gpu swiftshader_indirect &
export ANDROID_SERIAL=emulator-5574
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 2; done
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w app.tensorpass.lifecyclepoc.test/androidx.test.runner.AndroidJUnitRunner
./scripts/process_death_check.sh
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
OUT_DIR="captures/api$api/control" ./scripts/launcher_first_repro.sh broken_ownership
for mode in broken_ownership navigation_fix ownership_fix combined; do
  OUT_DIR="captures/api$api/$mode" ./scripts/browser_first_repro.sh "$mode"
done
adb emu kill
```

Read the runner summary and TC11 output. A successful adb command alone does
not establish test success. Inspect the root records and diagnostics for each
mode. Keep only package-specific excerpts when attaching evidence.
