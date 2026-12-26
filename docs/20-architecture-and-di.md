# 20 — Architecture and dependency injection by hand

*After this chapter you can divide an app into layers that can be tested separately, and wire them together in fifty lines without a framework.*

---

## Two layers, sometimes three

```
UI layer        composables  ←  view models
                                    ↑
(domain layer)                  use cases, only if needed
                                    ↑
data layer                      repositories  ←  Room, network, files
```

- Dependencies point **down** in this list: the UI knows the data layer, never the reverse.
- **Data flows up** as `Flow`s, **events go down** as function calls.
- Each fact has **one owner**. For stored data, that's a repository.

That's all of it. What a small app needs beyond this is naming things well.

---

## Repositories

A repository offers data in terms of your app and hides where it comes from:

```kotlin
data class Note(val id: Long, val title: String, val done: Boolean)

interface NotesRepository {
    val notes: Flow<List<Note>>
    suspend fun add(title: String)
    suspend fun setDone(id: Long, done: Boolean)
    suspend fun refresh()
}

class OfflineFirstNotes(
    private val dao: NoteDao,
    private val api: NotesApi,
    private val clock: Clock = Clock.System,
) : NotesRepository {

    override val notes = dao.observeAll().map { rows -> rows.map { Note(it.id, it.title, it.done) } }

    override suspend fun add(title: String) {
        require(title.isNotBlank()) { "a note needs a title" }
        dao.insert(NoteRow(0, title.trim(), false, clock.now().toEpochMilliseconds()))
    }

    override suspend fun setDone(id: Long, done: Boolean) = dao.setDone(id, done)

    override suspend fun refresh() = dao.replaceAll(api.list())
}
```

- It returns **your** types, not Room's or the server's.
- Its functions are main-safe.
- It has no state of its own apart from caches. The database is the truth.
- An interface is worth it when there's a second implementation, and a fake for tests is one.

---

## Use cases

When logic combines several repositories, or several view models need it, give it a class or just a function:

```kotlin
class ShareableText(private val notes: NotesRepository) {
    suspend operator fun invoke(): String =
        notes.notes.first().joinToString("\n") { (if (it.done) "[x] " else "[ ] ") + it.title }
}
```

If all it does is forward a call to a repository, leave it out. A layer that adds nothing costs time on every change.

---

## Wiring it by hand

"Dependency injection" means that a class gets what it needs through its constructor, instead of creating it or fetching it from somewhere. You don't need a library for that. You need **one place** where everything is put together:

```kotlin
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database by lazy { openDatabase(appContext) }
    private val api by lazy { NotesApi("https://api.example.com") }

    val notes: NotesRepository by lazy { OfflineFirstNotes(database.notes(), api) }
    val shareableText get() = ShareableText(notes)
}

class NotesApplication : Application() {
    val container by lazy { AppContainer(this) }
}

val Context.container: AppContainer
    get() = (applicationContext as NotesApplication).container
```

- `by lazy` creates things on first use. This keeps the start fast (chapter 07).
- A `val` is a singleton. A `get()` creates a new one each time.
- `NotesApplication` has to be in the manifest: `android:name=".NotesApplication"`.

At the top of the UI, hand out what each screen needs:

```kotlin
class NotesViewModel(private val notes: NotesRepository) : ViewModel() {
    val state = notes.notes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun onAdd(title: String) { viewModelScope.launch { notes.add(title) } }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppUi(container) }
    }
}

@Composable
fun AppUi(container: AppContainer) {
    val model = viewModel { NotesViewModel(container.notes) }
    val notes by model.state.collectAsStateWithLifecycle()
    Text("${notes?.size ?: 0} notes")
}
```

Workers, services and receivers have a context as well, and use `context.container`. They're created by the system, so nobody can pass them anything through a constructor.

> ⚠️ **Gotcha:** `context.container.notes` in the middle of a composable or a repository works, and brings back the problem that injection solves: a hidden dependency. Use the container only in the entry points.

---

## Why not `object`?

```kotlin
object Repository {                         // Bad
    lateinit var context: Context
    val notes = mutableListOf<Note>()
}
```

It's quick, and then: tests influence each other, nothing can be replaced by a fake, the order of initialisation matters, and `lateinit` crashes when a receiver starts the process without the activity. Constants and pure functions are fine at the top level. State and dependencies aren't.

---

## When a framework pays off

**Hilt** generates such a container at build time from annotations, checks that it's complete, and knows the scopes of activities and view models. It's the standard in larger teams. The costs are longer builds, generated code, and an amount of annotation vocabulary to learn.

By hand you're fine up to a few dozen classes. If you've passed everything through constructors, the move to Hilt later is mechanical.

---

## Packages

By feature, with the shared parts next to them:

```
com.example.notes
├── MainActivity.kt   NotesApplication.kt   AppContainer.kt
├── data/             NotesRepository, NotesDatabase, NotesApi
├── list/             ListScreen, ListViewModel
├── edit/             EditScreen, EditViewModel
└── ui/               theme, shared components
```

Not `activities/`, `viewmodels/`, `adapters/`. What changes together should be together.

---

## How much of this?

The official [architecture guide](https://developer.android.com/topic/architecture) describes a target for large apps. Take what solves a problem you have. For an app with two screens, a database, a repository and two view models are enough. An interface for every class, a use case for every call, and three versions of each data type make it worse.

What does pay off from the first day: a single source of truth, constructor parameters, and screens without logic.

---

## Rules of thumb

- UI knows data, data doesn't know UI.
- One owner for every fact, and everybody else observes.
- Dependencies through the constructor, assembled in one container.
- The container is used in entry points only.
- No layer that only forwards.
- Packages by feature.
