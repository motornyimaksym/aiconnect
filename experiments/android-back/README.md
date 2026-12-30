# Back Lab

Standalone reproduction for `tensorpass/aiconnect#1463`. No wallet, network, AI Connect dependency or real credentials.
Use JDK 17, Android SDK 36 and one unlocked API 35 emulator with Back Lab visible on Home or the first drawer page.

```sh
cd experiments/android-back
./gradlew testDebugUnitTest lintDebug connectedDebugAndroidTest
./gradlew installDebug
adb shell am start -S -a android.intent.action.VIEW -c android.intent.category.BROWSABLE \
  -d backlab://open -p demo.back --es mode BASELINE
```

Start two synthetic sessions. Press Home, tap Back Lab, press Back once and reopen it from Home.
Repeat the last command for each mode. Only the mode survives process death.

| Mode | Back | Owner | Expected on API 35 after external launch |
| --- | --- | --- | --- |
| BASELINE | System | Activity | Task finishes, locked |
| NAVIGATION | Background | Activity | Same task and deadline until recreation |
| OWNERSHIP | System | Process | Task finishes, sessions survive in the same process |
| COMBINED | Background | Process | Same task, sessions and deadline |

Lock ends both sessions. The first session sets a 30-minute elapsed-time deadline.
The older API 31 and 33 controls in the [full study][study] kept the task alive.
This one-screen sample has no approval UI or transport. Its results cannot establish the private wallet's cause.

### Launcher first, then Chrome

Select BASELINE with the command above, then run `adb shell am force-stop demo.back` once to start fresh.
Tap the icon, start two sessions, and tap this link on a page in Chrome. Press Back immediately and reopen
Back Lab from its icon. Repeat with COMBINED in both the command and the link.

```html
<a href="intent://open#Intent;scheme=backlab;package=demo.back;S.mode=BASELINE;end">Open Back Lab</a>
```

The [Redmi 12 reviewer](https://github.com/tensorpass/aiconnect/pull/2049#issuecomment-8182546399)
saw BASELINE lock and COMBINED keep both sessions. On the API 35 emulator, Android kept the launcher
task and BASELINE retained both sessions. The tests simulate Chrome's `VIEW` with `NEW_TASK | CLEAR_TOP`.

**HyperOS:** If the first test hangs at launch, temporarily enable **Open new windows while running in the
background** for Back Lab in system settings. Restore the previous setting after testing.

[Full study, video and test archive][study]

[study]: https://github.com/motornyimaksym/aiconnect/pull/1
