# Android Back after a browser handover

A single-screen experiment for the wallet report in `tensorpass/aiconnect#1463`.
The baseline lets Android handle Back and stores one synthetic session in the
Activity. The candidate keeps its deadline in process memory and backgrounds
the task on Back only at the single-window root with an active session.
Lock clears the deadline. No real wallet, network, keys or SDK changes.

## Reproduce

Use JDK 17, Gradle 9.3.0, Android SDK 36 and one unlocked API 35 emulator.
From the repository root run:

```sh
cd experiments/android-back
gradle connectedDebugAndroidTest
gradle installDebug
adb shell am start -S -n demo.back/.WalletActivity -a android.intent.action.VIEW -d backlab://open --ez baseline true
```

Tap **Start synthetic session**, press Home, reopen **Back Lab** from its icon
and press Back once. Reopen it again. In the baseline the Activity finishes and
the session is gone. Repeat the command with `--ez baseline false`. The candidate
should show the original deadline. Tap **Lock** to end the session.

The tests send MAIN programmatically. The baseline finish assertion targets
API 34+ because the API 31 and 33 controls retained the Activity. This sample
combines both changes and has no nested navigation or approval UI.

[Full four-mode study](https://github.com/motornyimaksym/aiconnect/pull/1) ·
[API 31–36 results](https://github.com/motornyimaksym/aiconnect/blob/b7c613f18d11c21922f6f5da881c625a1c115a41/experiments/android-lifecycle/docs/TEST_REPORT.md) ·
[Video](https://raw.githubusercontent.com/motornyimaksym/aiconnect/7cdb8687d5af0f4ccb440dfcc775776b5a21e50b/session-demo.mp4) ·
[Evidence archive](https://raw.githubusercontent.com/motornyimaksym/aiconnect/7cdb8687d5af0f4ccb440dfcc775776b5a21e50b/1463-test-evidence.zip)
