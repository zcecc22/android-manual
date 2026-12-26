# 22 — Testing

*After this chapter you can test view models, databases and screens on your computer in seconds, and know what still needs a device.*

---

## Two places

| | `src/test` | `src/androidTest` |
|---|---|---|
| Runs on | your computer | a device or emulator |
| Command | `./gradlew testDebugUnitTest` | `./gradlew connectedDebugAndroidTest` |
| Speed | seconds | minutes |
| For | nearly everything | what depends on real hardware, other apps, or performance |

The platform's classes are only stubs on your computer, and throw when called. **Robolectric** supplies real implementations, and with it Compose, Room and resources work in local tests. It isn't part of Jetpack, but Jetpack's own test libraries are built to work with it, and there's no substitute.

```kotlin
// app/build.gradle.kts
android {
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

dependencies {
    testImplementation(platform(libs.compose.bom))
    testImplementation(kotlin("test-junit"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("androidx.sqlite:sqlite-bundled-jvm:2.7.1")     // Room's driver for your computer
}
```

Android's test tools are based on JUnit **4**. JUnit 5 and later need a third-party plugin.

---

## View models

A view model is a class with a constructor and a flow. It uses the main thread, though, which doesn't exist in a plain test. So replace the dispatcher, with a rule you can use everywhere:

```kotlin
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

interface Notes {
    val titles: Flow<List<String>>
    suspend fun add(title: String)
}

class FakeNotes : Notes {
    override val titles = MutableStateFlow(emptyList<String>())
    var failure: IOException? = null
    override suspend fun add(title: String) {
        failure?.let { throw it }
        titles.update { it + title }
    }
}

class NotesModel(private val notes: Notes) : ViewModel() {
    val error = MutableStateFlow<String?>(null)
    val state = notes.titles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onAdd(title: String) {
        viewModelScope.launch {
            try { notes.add(title) } catch (e: IOException) { error.value = "Couldn't save" }
        }
    }
}

class NotesModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val notes = FakeNotes()
    private val model by lazy { NotesModel(notes) }     // after the rule has run

    @Test
    fun `an added note appears`() = runTest {
        backgroundScope.launch(main.dispatcher) { model.state.collect() }

        model.onAdd("Milk")

        assertEquals(listOf("Milk"), model.state.value)
    }

    @Test
    fun `a failure is reported`() = runTest {
        notes.failure = IOException("disk full")

        model.onAdd("Milk")

        assertEquals("Couldn't save", model.error.value)
    }
}
```

- `runTest` skips delays. A test of a one-hour timeout takes no time.
- `UnconfinedTestDispatcher` runs coroutines at once, which is convenient for view models. With `StandardTestDispatcher` you control the order yourself with `runCurrent()` and `advanceTimeBy()`.
- `backgroundScope` holds coroutines that never end. They're cancelled when the test is over.

> ⚠️ **Gotcha:** With `WhileSubscribed`, a state without a collector stays at its initial value. If your test always sees `null` or `Loading`, the `collect` in the background is missing.

> ⚠️ **Gotcha:** The `by lazy` matters. JUnit initialises the properties of the test class *before* it runs the rules. A view model created at that point finds no main dispatcher, silently runs on background threads instead, and the assertion comes too early.

Write **fakes**, small working implementations of your interfaces, rather than mocks. They can be reused, and they don't break when you change how something is called.

---

## Screens

The Compose test rule shows a composable, finds elements by what the user perceives, and acts on them:

```kotlin
@Composable
fun AddNote(onAdd: (String) -> Unit) {
    val title = rememberTextFieldState()
    Column {
        OutlinedTextField(title, label = { Text("Title") })
        Button(
            onClick = { onAdd(title.text.toString()); title.clearText() },
            enabled = title.text.isNotBlank(),
        ) { Text("Add") }
    }
}

@RunWith(AndroidJUnit4::class)
class AddNoteTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `adds and clears`() {
        val added = mutableListOf<String>()
        rule.setContent { AddNote(onAdd = { added += it }) }

        rule.onNodeWithText("Add").assertIsNotEnabled()
        rule.onNodeWithText("Title").performTextInput("Milk")
        rule.onNodeWithText("Add").performClick()

        assertEquals(listOf("Milk"), added)
        rule.onNodeWithText("Milk").assertDoesNotExist()
    }
}
```

- Import `createComposeRule` from `androidx.compose.ui.test.junit4.v2`. The older one without `v2` is deprecated. The newer one runs coroutines in order, as `runTest` does.
- Test the *screen*, which takes plain values, not the route with the view model.
- Find by text, content description or role. `Modifier.testTag("x")` with `onNodeWithTag` is the last resort.
- `rule.onRoot().printToLog("TAG")` prints the tree when something can't be found.
- The rule waits until the UI has settled. For things it can't know about, there's `rule.waitUntil { }`.

### Process death

`StateRestorationTester` simulates saving and restoring, and finds the bugs from chapter 07:

```kotlin
@RunWith(AndroidJUnit4::class)
class RestoreTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `the typed text survives`() {
        val tester = StateRestorationTester(rule)
        tester.setContent { AddNote(onAdd = {}) }
        rule.onNodeWithText("Title").performTextInput("Mil")

        tester.emulateSavedInstanceStateRestore()

        rule.onNodeWithText("Mil").assertExists()
    }
}
```

---

## Room

Against a real SQLite in memory. Don't fake the DAO to test queries, since the queries are what you want to test:

```kotlin
@Entity data class Item(@PrimaryKey val id: Long, val name: String)

@Dao interface ItemDao {
    @Insert suspend fun insert(item: Item)
    @Query("SELECT * FROM Item WHERE name LIKE :prefix || '%'") suspend fun startingWith(prefix: String): List<Item>
}

@Database(entities = [Item::class], version = 1, exportSchema = false)
abstract class ItemDb : RoomDatabase() { abstract fun items(): ItemDao }

@RunWith(AndroidJUnit4::class)
class ItemDaoTest {
    private lateinit var db: ItemDb

    @Before fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder<ItemDb>(context)
            .setDriver(BundledSQLiteDriver())
            .build()
    }

    @After fun close() = db.close()

    @Test
    fun `finds by prefix`() = runTest {
        db.items().insert(Item(1, "Milk"))
        db.items().insert(Item(2, "Bread"))

        assertEquals(listOf(Item(1, "Milk")), db.items().startingWith("Mi"))
    }
}
```

Test migrations with `MigrationTestHelper` (chapter 17), against the exported schemas.

---

## HTTP

Give your client the address of a small server in the test. The JDK has one, `com.sun.net.httpserver.HttpServer`, and it lets you check timeouts, error codes and broken JSON for real. That tells you more than a faked client does.

---

## Workers, notifications, intents

- **WorkManager** has `TestListenableWorkerBuilder` in `work-testing`, for running a single worker (chapter 27).
- **Robolectric's shadows** show what was passed to the system: `shadowOf(notificationManager).size()`, `shadowOf(application).nextStartedActivity`.

---

## On a device

Reserve this for what only a device can show:

- **Real process death, rotation and permissions**: by hand with `adb`, before each release.
- **Two or three end-to-end tests** of the most important paths.
- **Performance** with Macrobenchmark (chapter 37).
- **The release build.** Removed code shows only there (chapter 38).

---

## What to test

Most value per minute: the view models' logic, queries and migrations, parsing of what the server sends, and the restoring of state. Least: whether a `Text` shows the text that was passed to it.

---

## Rules of thumb

- Local tests with Robolectric first, device tests for what's left.
- Fakes for your own interfaces, the real thing for Room and HTTP.
- `runTest` and `MainDispatcherRule`, no `Thread.sleep`.
- Find elements as a user would, not by tags.
- One restoration test per screen that takes input.
- For each bug, first a test that fails.
