# 07 — Activities, processes and lifecycle

*After this chapter you can say what survives a rotation, what survives the system killing your app, and where to put each piece of state.*

---

## The activity

An activity is a window with a lifecycle. Modern apps mostly have one, and everything inside is Compose:

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NotesTheme { NotesApp() } }
    }
}
```

You never create one yourself. The system does, and tells it what's happening:

```
onCreate → onStart → onResume        it's visible and has focus
onPause → onStop → onDestroy         on the way out
```

| State | The activity is | Typical cause |
|---|---|---|
| `CREATED` | in memory, not visible | the user went to the home screen |
| `STARTED` | visible, maybe without focus | a dialog of another app, split screen |
| `RESUMED` | visible, with focus | the user is using it |
| `DESTROYED` | finished with | closed, or being recreated |

You override `onCreate` and rarely anything else. For the rest, use lifecycle-aware APIs, such as `collectAsStateWithLifecycle` (chapter 12) and `LifecycleStartEffect` (chapter 16), which start and stop on their own.

> ⚠️ **Gotcha:** `onDestroy` isn't guaranteed. If the process is killed, nothing is called. Save in `onStop` at the latest, or better, as soon as something changes.

---

## Configuration changes

When the user rotates the device, resizes the window, switches the language or the dark theme, the system by default **destroys the activity and creates a new one**, so that resources for the new configuration are loaded. The process lives on.

- An ordinary property of the activity: gone.
- `remember` in Compose: gone.
- A `ViewModel`: **survives**. That's its purpose (chapter 12).
- `rememberSaveable`: survives.

You can switch this off with `android:configChanges` in the manifest. Don't use it to paper over lost state, since the next section would still get you.

---

## Process death

When your app is in the background and memory is needed, the system kills the process. No callback, no exception. The user sees nothing of it: the app is still in the recents list, and on return the system starts a new process, recreates the activity, and hands it the **saved state**, a small bundle of data that was stored when the activity stopped.

So your user returns after an hour to a half-written note, and expects it to be there:

| | Rotation | Process death | User swipes the app away | Reinstall |
|---|---|---|---|---|
| `remember` | lost | lost | lost | lost |
| `retain`, `ViewModel`, singletons | kept (singletons too) | lost | lost | lost |
| `rememberSaveable`, `SavedStateHandle` | kept | kept | lost | lost |
| Database, files, DataStore | kept | kept | kept | lost, unless backed up |

The rule that follows from it:

- **Data** goes into the database, right away.
- **What the user was doing** goes into saved state: the current screen, the search text, the scroll position, the ID of the open note.
- **Everything else** is a cache and can be loaded again.

Saved state is meant for a few kilobytes. It goes through a system call with a limit of about 1 MB for the whole process, and exceeding it crashes the app with `TransactionTooLargeException`. Save the ID, not the note.

### Test it

It never happens on a developer's desk, which is why it's the most common bug in released apps. Provoke it:

```sh
# open the app, go to some screen, press Home, then
adb shell am kill com.example.notes
# and open it again from the recents list
```

Do that on every screen before a release. The developer option *Don't keep activities* tests something milder: it destroys the activity but not the process.

> ⚠️ **Gotcha:** *Force stop* and the stop button in Android Studio aren't the same thing. They end the task as well, so the app starts from scratch and the bug doesn't show.

---

## How likely is it?

The system ranks processes and kills from the bottom:

1. **Foreground**: showing the resumed activity, or running a receiver.
2. **Visible**: an activity that's visible without focus, or a foreground service.
3. **Service**: running a started service.
4. **Cached**: everything else. This is where you are seconds after the user leaves.

A cached process may get no CPU time at all. So a coroutine you started a moment ago may simply freeze, and possibly never continue. Work that has to be completed goes to WorkManager (chapter 27).

There's also a limit on memory: from Android 17, the system ends apps that use far more than the device can afford. <!-- API 37+ --> To find out why the app died the last time:

```kotlin
fun lastExit(context: Context): String? {
    val manager = context.getSystemService<ActivityManager>() ?: return null
    val info = manager.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return null
    return "reason=${info.reason} ${info.description}"
}
```

---

## Starting up

A **cold start** creates the process, then your `Application`, then the activity. A **warm start** finds the process still there. Everything in `Application.onCreate` and before the first frame makes the user wait:

```kotlin
class NotesApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // keep it empty: this runs for every start, also for a broadcast in the background
    }
}
```

The system shows a splash screen with your icon until the first frame. To keep it until the first data is there, use `core-splashscreen`:

```kotlin
class StartActivity : ComponentActivity() {
    private val model: StartViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !model.ready.value }
        super.onCreate(savedInstanceState)
        setContent { NotesApp() }
    }
}
```

---

## Context

Half of the platform's functions want a `Context`. It's the handle for everything that belongs to your app: resources, files, system services, starting activities. There are two that matter:

- **The activity** is a context with a theme and a window. Use it for anything visible.
- **`applicationContext`** lives as long as the process. Use it for everything that outlives a screen.

> ⚠️ **Gotcha:** A singleton or a `ViewModel` that holds an activity keeps it, and its whole UI, in memory after it has been destroyed. This is the classic Android leak. Store `context.applicationContext`.

In Compose, `LocalContext.current` gives you the activity's context.

---

## Tasks

A **task** is the stack of activities that the user sees as one card in the recents list. With a single activity you'll rarely think about it. One setting is worth knowing: if a notification or a link should reuse the running activity instead of putting a second one on top, declare `android:launchMode="singleTop"`. The new intent then arrives through `addOnNewIntentListener` (chapter 25).

---

## Rules of thumb

- One activity, and Compose inside.
- Data to the database at once, position and input to saved state, the rest is a cache.
- IDs in saved state, never objects or lists.
- `adb shell am kill` on every screen before you release.
- `applicationContext` for anything that lives longer than a screen.
- Nothing in `Application.onCreate` that isn't needed for the first frame.
