# 37 — Performance

*After this chapter you can measure start-up and scrolling, find the cause of a dropped frame, and get the large gains before you worry about the small ones.*

---

## In this order

1. **Test a release build.** Debug builds run Compose several times slower. Many "problems" don't exist (chapter 38).
2. **Add a baseline profile.** The largest gain for the least work.
3. **Measure**, and then change something.

---

## What to measure

| | Good | Look at it when over |
|---|---|---|
| Cold start until the first frame | < 500 ms | 1 s. The store counts 5 s as bad |
| Frame | 8 ms at 120 Hz | 16 ms, visible as stutter |
| Reaction to a tap | < 100 ms | 200 ms |
| ANR rate | 0 | 0.47 % of users per day, the store's limit |

```sh
adb shell am force-stop com.example.notes
adb shell am start -W -n com.example.notes/.MainActivity       # TotalTime
adb shell dumpsys gfxinfo com.example.notes | grep -A8 "Total frames"
```

Use a cheap, old device. Your users do.

---

## Macrobenchmark

Repeatable numbers come from a separate module of type `com.android.test`, which drives the installed app from outside:

```kotlin
class StartupBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test
    fun coldStart() = rule.measureRepeated(
        packageName = "com.example.notes",
        metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
        iterations = 10,
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.Partial(),
    ) {
        pressHome()
        startActivityAndWait()
        device.findObject(By.scrollable(true)).fling(Direction.DOWN)
    }
}
```

Run it on a real device. Look at the median, and for frames also at P95 and P99: the rare slow ones are what people feel.

For each run it stores a trace, which you can open in [Perfetto](https://ui.perfetto.dev). There you see what the main thread was doing in each millisecond.

---

## Baseline profiles

A freshly installed app is interpreted, and only compiled as it's used. A **baseline profile** lists the methods that matter for the start and the main paths, and they're compiled at installation. Google mentions improvements of around 30 % in start-up time.

Libraries such as Compose bring theirs along. Yours is recorded by a test with a `BaselineProfileRule`:

```kotlin
class ProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = "com.example.notes", includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        device.findObject(By.scrollable(true)).fling(Direction.DOWN)
    }
}
```

Android Studio has a template, *Baseline Profile Generator*, that sets up the module and the Gradle plugin. Then `./gradlew :app:generateBaselineProfile` writes the file, and you commit it. Do that again before larger releases.

For apps that aren't installed through the store, `androidx.profileinstaller` installs the profile at the first start.

---

## Start-up

Almost always the cause is work that nobody is waiting for:

- Initialising libraries in `Application.onCreate`, or in a `ContentProvider` that a library registers by itself. The merged manifest shows you which (chapter 06).
- Reading the disk on the main thread. StrictMode finds it (chapter 23).
- Waiting for the network before showing anything. Show what's in the database (chapter 19).

Create things on demand with `by lazy` (chapter 20). If the first *useful* content comes later than the first frame, tell the system with `ReportDrawnWhen { notes.isNotEmpty() }`, so that it's measured as well.

---

## Recomposition

Only when a trace or the Layout Inspector shows that something recomposes too often:

**1. State is read too high up.** Move the read down, or pass a lambda (chapter 09).

**2. State that changes each frame is read in composition.** Use `Modifier.offset { }` or `graphicsLayer { }`.

**3. Parameters are never equal.** Compose skips a function if all its parameters are the same. For types it knows to be *stable*, that means `equals`. For the others, such as `List`, the same instance.

```kotlin
@Composable
fun Tagged(all: List<Note>) {
    val open = remember(all) { all.filter { !it.done } }      // the same list, until `all` changes
    NoteColumn(open)
}

@Composable
fun NoteColumn(notes: List<Note>) {
    Column { for (n in notes) Text(n.title) }
}
```

Lambdas are remembered by the compiler. You don't have to wrap them.

The compiler can write down what it considers stable:

```kotlin
// app/build.gradle.kts
composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_reports")
}
```

If a class from a module without Compose is needed as a parameter and is really immutable, you can list it in a stability configuration file. `@Immutable` on your own class is a promise. If you break it, the screen shows old data.

---

## Lists

- `key` and `contentType` (chapter 11).
- No nested scrolling containers of the same direction.
- Load images in the size at which they're shown (chapter 19).
- Give images a fixed size, or else the list jumps when they arrive.
- Everything an item needs is computed in the view model.

---

## Memory

The usual leaks are in chapter 23. Beyond that:

- **Bitmaps** are nearly always the largest item. Width × height × 4 bytes, whatever the size of the file.
- **Caches need limits**: `LruCache` with a size in bytes.
- **Release caches** in `onTrimMemory`, when the UI is hidden.

From Android 17, the system enforces a limit that depends on the device's memory, and ends apps that exceed it. In `ApplicationExitInfo` you'll find the reason `REASON_MEMORY_LIMITER`, or before 37.2 `REASON_OTHER` with "MemoryLimiter" in the description. <!-- API 37+ --> To try it out:

```sh
adb shell am memory-limiter status
adb shell am memory-limiter manual <pid> 200
```

---

## Battery

- No wake locks of your own. WorkManager and foreground services have theirs.
- Location only as precise and as often as necessary, and only while visible.
- Bundle network requests. Each single one keeps the radio awake for seconds.
- Stop collecting when nobody is looking: `collectAsStateWithLifecycle`.

---

## Size

A smaller app is installed more often. R8 is the main lever (chapter 38). After that, look at what's in it: *Build > Analyze APK*. It's usually images, fonts and native libraries. WebP instead of PNG, and no libraries for one function.

---

## Rules of thumb

- A release build on a slow device. Anything else is guessing.
- Baseline profile first.
- Nothing on the main thread that isn't UI.
- Read state late, and pass the same objects.
- P95, not the average.
- After each change, measure again.
