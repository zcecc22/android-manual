# 15 — Coroutines on Android

*After this chapter you can choose the right scope for each piece of work, keep the main thread free, and make sure that work stops when it should and only then.*

---

## The main thread

The system calls your code on one thread: lifecycle callbacks, click handlers, composition, drawing. At 120 Hz there are 8 ms for a frame. If your code takes longer, a frame is dropped. If a touch gets no response for five seconds, the user is offered to close the app: an **ANR**, *application not responding*.

So, no disk, no network, no large computation on the main thread. Networking there throws `NetworkOnMainThreadException`. For the rest, nothing stops you, but `StrictMode` can tell you (chapter 23).

---

## Whose work is it?

Every coroutine runs in a scope, and the scope ends with its owner. So the question isn't "how do I start this", but "how long is this worth doing?"

| The work matters | Scope | Ends |
|---|---|---|
| while this composable is shown | `LaunchedEffect`, `rememberCoroutineScope()` | when it leaves the composition |
| while the screen exists | `viewModelScope` | when the screen is closed for good |
| while the activity exists | `lifecycleScope` | when it's destroyed, also by a rotation |
| as long as the process lives | your own application scope | with the process |
| no matter what | WorkManager | when it's done (chapter 27) |

Most work belongs in `viewModelScope`:

```kotlin
class EditorViewModel(private val repository: NoteWriter) : ViewModel() {
    val saving: StateFlow<Boolean>
        field = MutableStateFlow(false)

    fun onSave(text: String) {
        viewModelScope.launch {
            saving.value = true
            try {
                repository.save(text)
            } finally {
                saving.value = false
            }
        }
    }
}
```

It starts on `Dispatchers.Main.immediate`, so setting state before the first suspension takes effect at once.

`rememberCoroutineScope` is for work that a click starts and that only concerns the UI, such as scrolling or showing a snackbar. If saving ran there, it would be cancelled by a rotation.

---

## Work that must outlive the screen

The user taps *Save* and goes back. `viewModelScope` is cancelled, and so is the write. For writes that take moments, let the repository run them in a scope of the application:

```kotlin
interface NoteDao { suspend fun insert(text: String) }

class NoteWriter(
    private val dao: NoteDao,
    private val appScope: CoroutineScope,
) {
    suspend fun save(text: String) {
        appScope.async { dao.insert(text) }.await()
    }
}

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
```

If the caller is cancelled, only its `await` is. The insert goes on. If the insert fails, a caller that's still there gets the exception.

That protects against leaving the screen, not against the end of the process. An upload that must arrive belongs in WorkManager.

---

## Main-safe functions

A `suspend` function can be called from the main thread without a second thought. Whoever does the blocking, switches:

```kotlin
class NoteExporter(
    private val dir: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun export(name: String, text: String): Long = withContext(io) {
        val file = File(dir, name)
        file.writeText(text)
        file.length()
    }
}

NoteExporter(context.filesDir).export("a.txt", "hello")      // => 5
```

- Room's and DataStore's functions are main-safe already. Wrapping them in `withContext(Dispatchers.IO)` is noise.
- File access, `HttpURLConnection`, `ContentResolver` and most platform calls aren't.
- Pass the dispatcher in, with a default, and tests can replace it (chapter 22).

---

## Collecting flows in the UI

In Compose, `collectAsStateWithLifecycle` (chapter 12). Outside of it, `repeatOnLifecycle`, which stops when the activity isn't visible and starts over when it is:

```kotlin
class PlainActivity : ComponentActivity() {
    private val updates = flowOf(1, 2, 3)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                updates.collect { Log.d("Plain", "got $it") }
            }
        }
    }
}
```

> ⚠️ **Gotcha:** `lifecycleScope.launch { flow.collect { } }` without `repeatOnLifecycle` keeps going while the app is in the background, along with the location updates or the query behind it. The battery pays for that.

---

## Turning callbacks into coroutines

A callback that fires once becomes a `suspend` function, and one that fires repeatedly a `Flow`. For the platform's many listeners you'll need the second one often:

```kotlin
fun Context.onlineStatus(): Flow<Boolean> = callbackFlow {
    val manager = getSystemService<ConnectivityManager>()!!
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            trySend(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        }
        override fun onLost(network: Network) { trySend(false) }
    }
    trySend(manager.activeNetwork != null)
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}.distinctUntilChanged().conflate()
```

`awaitClose` keeps the flow open and cleans up when the collector goes away. Without it, `callbackFlow` throws.

(This one needs the permission `ACCESS_NETWORK_STATE`.)

---

## Errors

An exception that escapes from a `launch` crashes the app. So deal with the failures you expect where the coroutine starts:

```kotlin
class LoaderViewModel(private val load: suspend () -> String) : ViewModel() {
    val text = MutableStateFlow("")
    val error = MutableStateFlow<String?>(null)

    fun refresh() {
        viewModelScope.launch {
            try {
                text.value = load()
                error.value = null
            } catch (e: IOException) {
                error.value = "No connection"
            }
        }
    }
}
```

Catch what you can handle. A `NullPointerException` in your own code *should* crash, so that you hear about it.

> ⚠️ **Gotcha:** `catch (e: Exception)` and `runCatching` also catch the `CancellationException` that ends the coroutine. After a rotation you'll then see "Couldn't load", caused by nothing. If you have to catch broadly, rethrow it: `if (e is CancellationException) throw e`.

---

## Several at a time

Tapping *Refresh* twice shouldn't load twice. Keep the job:

```kotlin
class RefreshViewModel(private val load: suspend () -> Unit) : ViewModel() {
    private var job: Job? = null

    fun refresh() {
        if (job?.isActive == true) return          // ignore, or: job?.cancel()
        job = viewModelScope.launch { load() }
    }
}
```

No lock needed: this runs on the main thread only. Mutable state shared across threads needs `Mutex` or `MutableStateFlow.update`.

To search as the user types, use `flatMapLatest` or `collectLatest`, where the new value cancels the old work (chapters 11 and 12).

---

## Rules of thumb

- Choose the scope by how long the result matters.
- `viewModelScope` for screens, an application scope for short writes, WorkManager for promises.
- `suspend` functions switch dispatchers themselves. Callers never do.
- Collect with the lifecycle.
- Catch `IOException`, not `Exception`.
- Never `GlobalScope`, and `runBlocking` only in tests.
