# 23 — Debugging and tooling

*After this chapter you can read a crash, watch the app from the command line, and let the tools find problems before your users do.*

---

## Logcat

Everything on the device logs to one buffer. Filter for your app:

```sh
adb logcat --pid=$(adb shell pidof -s com.example.notes)
adb logcat AndroidRuntime:E *:S          # crashes only
adb logcat -b crash                      # the crash buffer, survives longer
adb logcat -c                            # clear it
```

```kotlin
private const val TAG = "NotesSync"

fun sync(count: Int) {
    Log.i(TAG, "syncing count=$count")
    try {
        check(count > 0) { "nothing to sync" }
    } catch (e: IllegalStateException) {
        Log.w(TAG, "sync skipped", e)
    }
}
```

In Android Studio, the filter `package:mine level:warn` does the same.

> ⚠️ **Gotcha:** Log messages stay in release builds, and on a rooted device or through `adb` they can be read. No tokens, no personal data. R8 can remove the debug calls (chapter 38).

---

## Reading a crash

```
FATAL EXCEPTION: main
Process: com.example.notes, PID: 4711
java.lang.IllegalStateException: Expected a note
    at com.example.notes.edit.EditViewModel.onSave(EditViewModel.kt:42)
    at com.example.notes.edit.EditScreenKt$EditScreen$1$1.invoke(EditScreen.kt:87)
    ...
Caused by: java.io.FileNotFoundException: ...
```

Read the **last** `Caused by` first, then look for the topmost line from your own package. `EditScreenKt$EditScreen$1$1` is a lambda within `EditScreen`.

In release builds the names are shortened. Chapter 38 shows how to translate them back.

**An ANR** isn't a crash, so there's no exception. The question is what the main thread was doing. The system writes all stacks to a trace, which you can get with `adb bugreport`, in the folder `FS/data/anr`. Look for the thread `main`. Often it's waiting for a lock that somebody else holds.

---

## Why did it die?

The user says "it just closes". The system remembers why:

```kotlin
fun exitReasons(context: Context): List<String> {
    val manager = context.getSystemService<ActivityManager>() ?: return emptyList()
    return manager.getHistoricalProcessExitReasons(null, 0, 10).map { info ->
        val reason = when (info.reason) {
            ApplicationExitInfo.REASON_CRASH -> "crash"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            ApplicationExitInfo.REASON_ANR -> "not responding"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "user"
            else -> "reason ${info.reason}"
        }
        "$reason: ${info.description}"
    }
}
```

For an ANR, `info.traceInputStream` even contains the trace. Log this at the next start, and send it along with your crash reports.

---

## `adb` for the awkward cases

```sh
adb shell am kill com.example.notes                          # process death (chapter 07)
adb shell cmd uimode night yes                               # dark mode
adb shell settings put system font_scale 2.0                 # large text
adb shell wm size 1600x2560 && adb shell wm density 320      # act like a tablet, "reset" to undo
adb shell dumpsys deviceidle force-idle                      # Doze (chapter 27)
adb shell cmd jobscheduler run -f com.example.notes 1        # run a scheduled job now
adb shell pm revoke com.example.notes android.permission.CAMERA
adb shell dumpsys activity activities | grep -A3 notes       # what's on the stack
adb shell run-as com.example.notes ls files                  # the app's files, debug builds only
adb exec-out screencap -p > screen.png
```

---

## StrictMode

It reports disk and network access on the main thread, and resources that weren't closed. Turn it on in debug builds, as the first thing in `Application.onCreate`:

```kotlin
fun enableStrictMode() {
    StrictMode.setThreadPolicy(
        StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build(),
    )
    StrictMode.setVmPolicy(
        StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build(),
    )
}
```

Begin with `penaltyLog()`. Libraries and the platform cause a few hits themselves. Once it's quiet, `penaltyDeath()` for the thread policy keeps it so.

---

## Lint

Android's lint knows several hundred mistakes: APIs that are newer than your `minSdk`, missing permissions, untranslated strings, wrong use of Compose. Run it in CI:

```sh
./gradlew lintDebug
```

```kotlin
// app/build.gradle.kts
android {
    lint {
        warningsAsErrors = true
        checkDependencies = true
        disable += "GradleDependency"            // newer versions exist: no reason to fail
        baseline = file("lint-baseline.xml")     // existing problems, for an old project
    }
}
```

To suppress a single finding, put `@SuppressLint("...")` on the smallest possible element, with a reason next to it.

---

## Android Studio's windows

| Window | Answers |
|---|---|
| **Layout Inspector** | which composable is that, how large is it, how often does it recompose? |
| **Profiler** | what takes the time, what allocates, what leaks? (chapter 37) |
| **App Inspection** | what's in the database, which requests were made, which work is scheduled? |
| **Device Explorer** | the app's files |
| **Running Devices** | the device's screen in the IDE |

In the debugger, a breakpoint can log an expression instead of stopping (*right click, uncheck Suspend*). For anything to do with timing, that's the better choice, since stopping changes the behaviour.

---

## Leaks

After closing a screen, its view model and activity should be gone. In the profiler, take a heap dump, filter by *Activity/Fragment Leaks*, and look at the references that hold on to the object. The usual culprits:

- a singleton with an activity's `Context`
- a listener that was never unregistered
- a coroutine in a scope that's never cancelled

---

## Beyond your desk

You need crash reports from the field. Google Play's console shows crashes and ANRs under *Android vitals* without any code in your app. If more than about 1 % of users per day are affected, your ranking in the store suffers.

---

## Rules of thumb

- Last `Caused by`, then the first line that's yours.
- Constant tags, constant message texts, values as `key=value`.
- StrictMode in every debug build.
- Lint in CI, with warnings as errors.
- Learn five `adb` commands by heart: `logcat`, `am kill`, `pm clear`, `font_scale`, `uimode`.
- Log the exit reason at the next start.
