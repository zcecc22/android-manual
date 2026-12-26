# 12 — ViewModel and UI state

*After this chapter you can put a screen's logic into a view model, describe everything the screen shows as one value, and connect the two so that nothing runs in vain.*

---

## What a view model is for

A `ViewModel` is an object that outlives configuration changes. It holds the state of a screen and starts its work. When the screen is really finished, its `viewModelScope` is cancelled:

```kotlin
class CounterViewModel : ViewModel() {
    val count: StateFlow<Int>
        field = MutableStateFlow(0)

    fun increment() = count.update { it + 1 }
}

@Composable
fun CounterRoute(model: CounterViewModel = viewModel()) {
    val count by model.count.collectAsStateWithLifecycle()
    Button(onClick = model::increment) { Text("$count") }
}
```

`viewModel()` creates it the first time and returns the same one afterwards, even in a new activity after a rotation.

It doesn't survive process death. For that there's a section below.

---

## One state for the screen

Describe what the screen shows as an immutable type. When the alternatives exclude each other, use a sealed one:

```kotlin
sealed interface NotesUiState {
    data object Loading : NotesUiState
    data class Ready(
        val notes: List<Note>,
        val query: String = "",
        val message: String? = null,
    ) : NotesUiState
}
```

A single value can't contradict itself. Five separate flows for `loading`, `error`, `notes`, `query` and `message` can say "loading" and "failed" at once.

Name things for what is, not for what should happen: `message = "Saved"`, and not `showSnackbar = true`.

---

## A complete view model

```kotlin
interface NotesRepository {
    fun notes(query: String): Flow<List<Note>>
    suspend fun delete(id: Long)
}

class NotesViewModel(
    private val repository: NotesRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {

    private val query = saved.getStateFlow("query", "")
    private val message = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<NotesUiState> =
        combine(
            query.flatMapLatest { repository.notes(it) },
            query,
            message,
        ) { notes, q, msg -> NotesUiState.Ready(notes, q, msg) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotesUiState.Loading)

    fun onQueryChange(text: String) { saved["query"] = text }

    fun onDelete(id: Long) {
        viewModelScope.launch {
            try {
                repository.delete(id)
                message.value = "Note deleted"
            } catch (e: IOException) {
                message.value = "Couldn't delete the note"
            }
        }
    }

    fun onMessageShown() { message.value = null }
}
```

- **Inputs** are the query, the messages and the data. **The output** is computed from them. Nobody assigns `state`.
- **`flatMapLatest`** switches to a new query and drops the old one.
- **`stateIn`** makes a `StateFlow` out of it. `WhileSubscribed(5_000)` runs the database query only while somebody is looking, and keeps going for five seconds after, so that a rotation doesn't restart it.
- **Functions for events** are named after what happened, `onDelete`, and return nothing. The UI learns about the result through the state.

---

## Collecting

```kotlin
@Composable
fun NotesRoute(model: NotesViewModel, onOpen: (Long) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    NotesScreen(state, model::onQueryChange, model::onDelete, onOpen, model::onMessageShown)
}

@Composable
fun NotesScreen(
    state: NotesUiState,
    onQueryChange: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onMessageShown: () -> Unit,
) {
    when (state) {
        NotesUiState.Loading -> CircularProgressIndicator()
        is NotesUiState.Ready -> LazyColumn {
            items(state.notes, key = { it.id }) { Text(it.title, Modifier.clickable { onOpen(it.id) }) }
        }
    }
}
```

`collectAsStateWithLifecycle` stops collecting when the app isn't visible. Then `WhileSubscribed` stops the work behind it. Plain `collectAsState` goes on in the background.

Only the *route* knows the view model. The *screen* can be previewed and tested with plain values.

> ⚠️ **Gotcha:** `model.state.value` in a composable reads the value once and doesn't subscribe. The screen never updates. Lint reports it.

---

## One-time events

A snackbar should appear once, not again after each rotation. The simple solution is to treat the message as state, and to report when it has been shown:

```kotlin
@Composable
fun Messages(message: String?, host: SnackbarHostState, onShown: () -> Unit) {
    LaunchedEffect(message) {
        if (message != null) {
            host.showSnackbar(message)
            onShown()
        }
    }
}
```

You'll see designs with a `Channel` or a `SharedFlow` of events instead. They lose events when nobody is collecting, for example during a rotation. State can't be lost.

Navigation usually isn't an event of the view model's at all. A click on a row goes directly from the screen to the navigator (chapter 13). Only if navigating depends on a result, as after a login, does it go through the state: `loggedIn = true`.

---

## Surviving process death

`SavedStateHandle` is a map that's part of the saved state. `getStateFlow` watches one key, `saved["query"] = text` writes it.

Store the few things that let you restore the rest: the query, a filter, the ID. The notes themselves come from the database.

For the text of an editor, keep a `TextFieldState` in the composable with `rememberTextFieldState`, which is saved automatically, and pass the text to the view model on saving. Or save drafts to the database as the user types.

---

## Getting dependencies in

A view model with constructor parameters needs somebody to build it. `viewModel { }` takes a lambda for that:

```kotlin
@Composable
fun NotesEntry(repository: NotesRepository, onOpen: (Long) -> Unit) {
    val model = viewModel { NotesViewModel(repository, createSavedStateHandle()) }
    NotesRoute(model, onOpen)
}
```

The lambda runs only when the model doesn't exist yet. Where the `repository` comes from is the subject of chapter 20.

An ID belongs in the constructor too: `viewModel(key = "note-$id") { NoteViewModel(id, repository) }`. In a Navigation 3 entry, you can leave out the key, because each entry has its own store.

---

## What doesn't belong in one

- **A `Context`, a view, a composable, a `NavBackStack`.** They have shorter lives than the model, and so they leak.
- **Strings for the user**, when your app is translated. The language can change while the model stays. Expose a resource ID or a sealed type, and let the UI turn it into text.
- **Pure UI state**, such as whether a menu is open. That's fine in the composable.
- **Business rules that several screens need.** Those go to the repository or a plain class.

> ⚠️ **Gotcha:** `viewModelScope` ends with the screen. If the user taps *Save* and goes back at once, the write is cancelled. Do work that must be finished in a scope that lives longer (chapter 15), or with WorkManager.

---

## Testing

It's a class with a constructor and a flow. No device needed:

```kotlin
class FakeNotes(private val all: List<Note>) : NotesRepository {
    val deleted = mutableListOf<Long>()
    override fun notes(query: String) = flowOf(all.filter { query in it.title })
    override suspend fun delete(id: Long) { deleted += id }
}
```

Chapter 22 shows the test.

---

## Rules of thumb

- One immutable state per screen, computed from its inputs.
- `stateIn(viewModelScope, WhileSubscribed(5_000), initial)` in the model, `collectAsStateWithLifecycle()` in the UI.
- Events go up as function calls, results come down as state.
- Route gets the model, screen gets values.
- Inputs in `SavedStateHandle`, data in the database.
- No `Context` in a view model.
