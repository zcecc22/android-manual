# 16 — Side effects in Compose

*After this chapter you can start and stop work together with a piece of UI, and choose the right effect without trial and error.*

---

## Why effects exist

A composable may run at any time and any number of times. So its body must not *do* anything, only describe (chapter 08). Things that happen belong in one of two places:

- **In an event handler**, if the user causes them. `onClick = { model.save() }`. That's most cases.
- **In an effect**, if being on the screen causes them: starting an animation, registering a listener, showing a snackbar for a message.

Before you write an effect, ask whether it's an event after all, or work for the view model. Loading data is, usually.

---

## `LaunchedEffect`: a coroutine

It starts when it enters the composition, and is cancelled when it leaves. When a key changes, it's cancelled and started anew:

```kotlin
@Composable
fun Toast(message: String, onGone: () -> Unit) {
    LaunchedEffect(message) {
        delay(3.seconds)
        onGone()
    }
    Text(message)
}
```

With a new `message`, the three seconds begin again. The rule for keys: **everything that the effect uses, and whose change should restart it**.

`LaunchedEffect(Unit)` runs once per appearance. That isn't *once per app*. After a rotation, or on returning to the screen, it runs again. So a `LaunchedEffect(Unit) { model.load() }` loads again each time. Let the model's `stateIn` take care of it (chapter 12).

---

## `rememberUpdatedState`: the current value without a restart

In the example above, `onGone` isn't a key. If the caller passes a new lambda in the meantime, the effect still calls the old one. Making it a key would restart the timer. This is the way out:

```kotlin
@Composable
fun Splash(onTimeout: () -> Unit) {
    val currentOnTimeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(Unit) {
        delay(2.seconds)
        currentOnTimeout()
    }
}
```

> **Coming from web/React:** `LaunchedEffect` is `useEffect` with a cancellable coroutine. The stale closure is the same problem, and `rememberUpdatedState` is the "latest ref" pattern. There's no lint rule that lists all missing keys for you.

---

## `DisposableEffect`: register and unregister

For anything that needs cleaning up:

```kotlin
@Composable
fun BatteryLevel(onChange: (Int) -> Unit) {
    val context = LocalContext.current
    val currentOnChange by rememberUpdatedState(onChange)

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                currentOnChange(intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
}
```

`onDispose` has to be the last statement. It runs when the effect leaves or a key changes.

---

## Following the lifecycle

A composable stays in the composition when the user goes to the home screen. For a camera or a location listener, that's too long. These follow visibility instead:

```kotlin
@Composable
fun CameraPreview(camera: Camera) {
    LifecycleStartEffect(camera) {
        camera.start()
        onStopOrDispose { camera.stop() }
    }
}

@Composable
fun RecheckOnReturn(check: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { check() }
}
```

`LifecycleResumeEffect` with `onPauseOrDispose` does the same for focus. `ON_RESUME` is the moment to check again whether a permission was granted in the settings (chapter 24).

---

## `rememberCoroutineScope`: a coroutine from an event

`LaunchedEffect` is called during composition, so you can't use it in a click handler. For that, take a scope:

```kotlin
@Composable
fun SaveWithSnackbar(host: SnackbarHostState, onUndo: () -> Unit) {
    val scope = rememberCoroutineScope()
    Button(
        onClick = {
            scope.launch {
                val result = host.showSnackbar("Note deleted", actionLabel = "Undo")
                if (result == SnackbarResult.ActionPerformed) onUndo()
            }
        },
    ) { Text("Delete") }
}
```

> ⚠️ **Gotcha:** `scope.launch` straight in the body of a composable starts a new coroutine on each recomposition. Lint reports it. It belongs in the handler.

---

## State from elsewhere

`produceState` runs a coroutine and shows its results as state:

```kotlin
@Composable
fun rememberFileSize(file: File): State<Long?> = produceState<Long?>(null, file) {
    value = withContext(Dispatchers.IO) { file.length() }
}
```

`snapshotFlow` goes the other way, from Compose state to a flow:

```kotlin
@Composable
fun ReportScrolling(listState: LazyListState, onReached: (Int) -> Unit) {
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .filter { it % 10 == 0 }
            .distinctUntilChanged()
            .collect(onReached)
    }
}
```

---

## `SideEffect`

It runs after every successful recomposition, for passing a value to something that isn't Compose. You'll hardly need it:

```kotlin
@Composable
fun Track(analytics: Analytics, screen: String) {
    SideEffect { analytics.currentScreen = screen }
}
```

---

## Which one?

| I want to | Use |
|---|---|
| react to a click | the event handler |
| react to a click with a coroutine | `rememberCoroutineScope`, or the view model |
| run a coroutine while something is shown | `LaunchedEffect(keys)` |
| register and unregister something | `DisposableEffect(keys)` |
| do that only while the app is visible | `LifecycleStartEffect(keys)` |
| react when the user comes back | `LifecycleEventEffect(ON_RESUME)` |
| show the result of a flow | `collectAsStateWithLifecycle` |
| compute something from state | nothing. An expression, or `remember(keys)` |

> ⚠️ **Gotcha:** An effect that sets one state when another changes is a sign that one of them should be computed. `LaunchedEffect(a, b) { sum = a + b }` shows a wrong value for one frame. Write `val sum = a + b`.

---

## Rules of thumb

- Event handler first, view model second, effect third.
- Keys are what should restart the effect. `rememberUpdatedState` for the rest it uses.
- Whatever is registered in an effect is unregistered in the same effect.
- Sensors, camera and location follow the lifecycle, not the composition.
- `LaunchedEffect(Unit)` runs again after a rotation.
