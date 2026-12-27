# Android wallet lifecycle experiment

Independent synthetic reproduction for [TensorPass #1463](https://github.com/tensorpass/aiconnect/issues/1463).
No private wallet code, credentials, real connections or SDK changes. The app accepts
synthetic handovers even while locked. Never use it to authorize a real transaction.

| Mode | Session owner | Root Back with an active session |
| --- | --- | --- |
| broken_ownership | Activity | Platform |
| navigation_fix | Activity | Background task |
| ownership_fix | Application | Platform |
| combined | Application | Background task |

## Reproduce

Run the commands below from `experiments/android-lifecycle`.

Use a dedicated, unlocked emulator, JDK 17+, Android SDK 36, adb and Python 3.
Use one connected device for Gradle. Set ANDROID_SERIAL for the shell scripts
if multiple devices are connected. The scripts reinstall only the debug PoC
and stop its process, so existing synthetic sessions are discarded.

```bash
./gradlew assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
./gradlew :app:connectedDebugAndroidTest
./scripts/process_death_check.sh
./scripts/launcher_first_repro.sh broken_ownership
for mode in broken_ownership navigation_fix ownership_fix combined; do
    ./scripts/browser_first_repro.sh "$mode"
done
```

The scripts tap the Lifecycle POC icon on Home or the first app drawer page.
Keep it visible there. Evidence goes to ignored captures/ directories.
The browser script injects VIEW from adb. For an app-originated VIEW install
external-client/build/outputs/apk/debug/external-client-debug.apk as well as
app/build/outputs/apk/debug/app-debug.apk. Start each mode with the wallet
force-stopped. Choose the mode in the external client, open the wallet, unlock,
start a second session, press Home, tap the wallet icon and press Back once.
Reopen from Home and inspect the session count, lock and deadline. Lock explicitly.

See the [lightweight emulator instructions](docs/EMULATOR_MATRIX.md) for API 31, 33 and 34.

Read the [analysis](docs/ROOT_CAUSE_ANALYSIS.md), [proposed fix](docs/PROPOSED_FIX.md),
[test results](docs/TEST_REPORT.md) and [gesture procedure](docs/GESTURES.md).
