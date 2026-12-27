# What the experiment establishes

[Issue #1463](https://github.com/tensorpass/aiconnect/issues/1463) reports loss of
connections and immediate locking on Redmi 12, HyperOS 2, Android 15. The reporter
tested TensorPass 0.2.6 and AI Connect 0.1.24. The public wallet label identifies
closed source. The local SDK checkout was f45c26b18851b5b1c964292af4ea6dba6c3e4baa. No SDK changes are proposed.

## Android 15 task behavior — high confidence for the recorded task shape

In [ActivityClientController.shouldMoveTaskToBack](https://android.googlesource.com/platform/frameworks/base/+/android-15.0.0_r1/services/core/java/com/android/server/wm/ActivityClientController.java#1743)
the platform considers the root, base component, top activity, Home launch source
and main launcher intent. A matching MAIN intent alone is insufficient.
[ActivityRecord](https://android.googlesource.com/platform/frameworks/base/+/android-15.0.0_r1/services/core/java/com/android/server/wm/ActivityRecord.java)
stores the launch source at creation. In the observed singleTop reuse path,
a MAIN relaunch reached onNewIntent while the existing root record retained VIEW.
Calling setIntent in the Activity changes the app-side intent. It did not rewrite
the server-side record in these runs. Other launch modes, task flags, OEM policies
or replacement of the root can produce different results.
See [Android task navigation](https://developer.android.com/guide/components/activities/tasks-and-back-stack).

## Session loss — demonstrated mechanism, unconfirmed product cause

The broken mode deliberately locks and ends sessions during Activity destruction.
The same platform Back can destroy the Activity while leaving the process-owned
runtime alive. Conversely, moving the task back avoids this destruction but cannot
save Activity-owned sessions during recreation. These outcomes isolate the two axes.

Only maintainers can verify the real manifest, task flags, Back callbacks, WebView
or service ownership, socket shutdown and lock policy. A different disconnect path
or process exit could look identical. Correlate task ID, PID, Activity instance,
lock reason, monotonic deadline and redacted session counts in the affected build.
No real browser connection or private wallet was tested. A synthetic coroutine
does not establish transport reliability while Android suspends a process.

## Version controls

On the tested AOSP API 31 and 33 images, the externally rooted task stopped
after Back and retained its Activity. With the same manifest and VIEW handover
on the API 34 image, Back finished the Activity. Treat this as an observation
for these images, flags and task shape. API 32 and OEM variants are untested.

For the older controls, the instrumentation verifies the retained session
after a second stop (the first was Home), then separately calls finish() to
compare the two ownership strategies. Destruction from this second action
must not be attributed to Back. The adb launcher scripts never issue that
extra finish and provide an independent task-level control.
