# Local verification · 27 December 2026

Debug builds, Android test APK, JVM tests, lint and release manifest merge succeeded
with Gradle 9.3.0. JVM results were 13 Back policy, 13 runtime and one mode matrix
test. Lint reported zero errors, 19 app warnings and 13 external-client warnings.
The merged release manifest excludes the debug receiver. The debug receiver requires
android.permission.DUMP. The launcher and synthetic handover remain exported.

| Emulator | AndroidJUnitRunner | TC11 outside instrumentation |
| --- | --- | --- |
| Android 12, API 31 | 25 passed, 50.016 s | PID 2338 → 2371 |
| Android 13, API 33 | 25 passed, 51.305 s | PID 2623 → 2653 |
| Android 14, API 34 | 25 passed, 60.697 s | PID 2430 → 2464 |
| Android 15, API 35 | 25 passed, 55.646 s | PID 15717 → 15753 |
| Android 16, API 36 (36.1 image) | 25 passed, 99.981 s | PID 5788 → 5820 |

Each emulator ran the same APKs using adb install -r -t followed by
`adb shell am instrument -w app.tensorpass.lifecyclepoc.test/androidx.test.runner.AndroidJUnitRunner`.
TC11 established one unlocked synthetic session with a deadline, verified a live PID,
used am kill, required the PID to disappear, then queried a newly started receiver.
All five returned locked=true, sessions=0, deadline=none. No reinstall, reset or
instrumentation between observations. This covers process state, not task restoration
after low-memory eviction. The in-suite fresh runtime test alone cannot prove death.

## Version comparison

The [minimal AVDs](EMULATOR_MATRIX.md) used AOSP x86_64, one virtual CPU,
480×800 at 160 dpi and 2048 MiB effective guest RAM after emulator adjustment.
On API 31, the first suite passed 22/25. TC17, the Activity-owner case and
the process-owner case assumed platform Back would always finish the root.
The first run and timeout logs are retained locally. The app
APK stayed unchanged. Only instrumentation assertions and control steps changed.

| Platform Back after VIEW → Home → launcher | Observed result |
| --- | --- |
| API 31 and 33 | Task stopped, Activity and session retained |
| API 34, 35 and 36 | Root finished, Activity-owned session lost, process-owned session retained |

On 31 and 33, the two ownership tests check the retained Activity after Back,
then finish it explicitly to test teardown. The launcher scripts independently
leave the task as Back left it. TC17 checks delegation and stop without an
app-initiated background action. Neither a synthetic finish nor the test cleanup
counts as a Back-induced loss. The same 25 tests run on each platform.

## Task evidence on API 35

The launcher control (task 183) recorded nexuslauncher, MAIN/LAUNCHER and
STOPPED with finishing=false after Back. It tests task survival without a session.
Each shell VIEW case below retained VIEW through a real launcher tap and logged
onNewIntent MAIN. The instrumentation counterparts use a programmatic MAIN relaunch
and assert runtime state directly.

| Mode | Task | After Back | Session outcome in instrumentation |
| --- | --- | --- | --- |
| broken_ownership | 184 | onDestroy finishing=true, endAll ACTIVITY_DESTROYED | Locked, zero |
| navigation_fix | 185 | Moved to background | Unlocked, retained |
| ownership_fix | 186 | onDestroy finishing=true | Unlocked, retained in process |
| combined | 187 | Moved to background | Unlocked, retained |

## Coverage and limits

| Cases | Evidence |
| --- | --- |
| TC01–03 | Launcher control, four VIEW variants, Home and reopen |
| TC04–05 | Rotation in all modes and Settings pop |
| TC06–07 | AndroidX predictive commit and injected Back key |
| TC08–10 | Two sessions, accelerated auto-lock, explicit lock |
| TC11 | Separate shell check described above |
| TC12–13 | Synthetic stream reaches threshold and finishes, independent session termination |
| TC14–15 | Repeated Back and pending approval cancellation |
| TC16–18 | Recreation in all modes, platform delegation without sessions, deadline continuity |
| TC19 | JVM test injects a failed moveTaskToBack and checks finish |
| TC20 | AndroidX start, progress, cancel callbacks and unchanged state |

Additional regressions cover stale VIEW replay after explicit lock and approval
clearing on lock. TC12 does not measure network traffic or guarantee execution
during OS suspension. See [manual steps](GESTURES.md) for unverified SystemUI
gestures and physical three-button taps. No HyperOS, real wallet or Chrome run.

Filtered task and lifecycle excerpts show the root intent, launch source and state
on [API 31](evidence/api31.txt), [API 33](evidence/api33.txt),
[API 34](evidence/api34.txt) and [API 35](evidence/api35.txt). Full captures stay local.

## API 36 demonstration

The local recording uses the external client and
two synthetic sessions per run. Task 72 logged endAll count=2 with
ACTIVITY_DESTROYED. Reopening created a new Activity in task 73. In combined
mode, task 74 moved to the background, resumed the same Activity and ended
both sessions only at EXPLICIT_LOCK. The recording is excluded from Git.
