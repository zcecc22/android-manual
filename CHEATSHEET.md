# Android Cheatsheet

Fast lookup. Each section links to the chapter that explains it.

---

## Build · [Ch. 06](docs/06-project-gradle-manifest.md) · [Ch. 38](docs/38-r8-signing-release.md)

```kotlin
// app/build.gradle.kts
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.example.notes"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.example.notes"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes { release { optimization { enable = true } } }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
}
```

```sh
./gradlew installDebug          ./gradlew testDebugUnitTest      ./gradlew lintDebug
./gradlew assembleRelease       ./gradlew bundleRelease          ./gradlew :app:dependencies
```

---

## Activity · [Ch. 05](docs/05-orientation.md) · [Ch. 07](docs/07-activities-processes-lifecycle.md)

```kotlin
class CheatActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NotesTheme { NotesApp() } }
    }
}
```

| Survives | Rotation | Process killed | App closed by the user |
|---|---|---|---|
| `remember` | no | no | no |
| `ViewModel` | yes | no | no |
| `rememberSaveable`, `SavedStateHandle` | yes | yes | no |
| Room, DataStore, files | yes | yes | yes |

---

## Compose · [Ch. 08](docs/08-compose-basics.md) · [Ch. 09](docs/09-state-and-recomposition.md)

```kotlin
@Composable
fun Counter(modifier: Modifier = Modifier) {
    var count by rememberSaveable { mutableIntStateOf(0) }
    Button(onClick = { count++ }, modifier = modifier) { Text("Clicked $count times") }
}

@Preview(showBackground = true)
@Composable
private fun CounterPreview() { NotesTheme { Counter() } }
```

| I need | Write |
|---|---|
| state until it leaves the screen | `remember { mutableStateOf(x) }` |
| the same, after rotation and process death | `rememberSaveable { mutableStateOf(x) }` |
| recompute only when `a` changes | `remember(a) { f(a) }` |
| fewer updates than the input has | `remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }` |
| a flow as state | `flow.collectAsStateWithLifecycle()` |

---

## Layout · [Ch. 10](docs/10-layout-and-modifiers.md) · [Ch. 33](docs/33-adaptive-layouts-edge-to-edge.md)

```kotlin
@Composable
fun Row1(title: String, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { }.padding(16.dp),      // the click area includes the padding
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onDelete) {
            Icon(painterResource(R.drawable.delete), contentDescription = "Delete $title")
        }
    }
}

@Composable
fun Page(titles: List<String>) {
    Scaffold(topBar = { TopAppBar(title = { Text("Notes") }) }) { padding ->
        LazyColumn(contentPadding = padding) {
            items(titles, key = { it }) { Row1(it, onDelete = {}) }
        }
    }
}
```

`Column`, `Row`, `Box`. `weight` shares what's left. `size` asks, `requiredSize` insists. `imePadding`, `systemBarsPadding`, `safeDrawingPadding` for insets.

---

## View model · [Ch. 12](docs/12-viewmodel-ui-state.md)

```kotlin
sealed interface CheatState {
    data object Loading : CheatState
    data class Ready(val notes: List<Note>) : CheatState
}

class CheatViewModel(source: Flow<List<Note>>) : ViewModel() {
    val state: StateFlow<CheatState> = source
        .map { CheatState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CheatState.Loading)

    fun onDelete(id: Long) { viewModelScope.launch { } }
}

@Composable
fun CheatRoute(source: Flow<List<Note>>) {
    val vm = viewModel { CheatViewModel(source) }
    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        CheatState.Loading -> CircularProgressIndicator()
        is CheatState.Ready -> Text("${s.notes.size} notes")
    }
}
```

---

## Navigation · [Ch. 13](docs/13-navigation.md)

```kotlin
@Serializable data object Home : NavKey
@Serializable data class Editor(val id: Long) : NavKey

@Composable
fun CheatNav() {
    val backStack = rememberNavBackStack(Home)
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryProvider = entryProvider {
            entry<Home> { Button(onClick = { backStack.add(Editor(1)) }) { Text("Open") } }
            entry<Editor> { key -> Text("Note ${key.id}") }
        },
    )
}
```

---

## Effects · [Ch. 16](docs/16-side-effects-in-compose.md)

| When | Use |
|---|---|
| on a click | the event handler, with `rememberCoroutineScope()` for suspending calls |
| when a key changes | `LaunchedEffect(key) { }` |
| register and unregister | `DisposableEffect(key) { onDispose { } }` |
| only while visible | `LifecycleStartEffect(key) { onStopOrDispose { } }` |
| the latest value in a long-running effect | `rememberUpdatedState(value)` |

---

## Coroutines · [Ch. 04](docs/04-coroutines-and-flow.md) · [Ch. 15](docs/15-coroutines-on-android.md)

| Work | Scope |
|---|---|
| for a screen's data | `viewModelScope` |
| for an animation or a snackbar | `rememberCoroutineScope()` |
| must survive the screen | the application's own scope |
| must survive the process | WorkManager |

```kotlin
suspend fun loadText(file: File): String = withContext(Dispatchers.IO) { file.readText() }
```

---

## Room · [Ch. 17](docs/17-room.md)

```kotlin
@Entity(tableName = "items")
data class Item(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Dao
interface ItemDao {
    @Query("SELECT * FROM items ORDER BY name") fun all(): Flow<List<Item>>
    @Upsert suspend fun save(item: Item)
    @Query("DELETE FROM items WHERE id = :id") suspend fun delete(id: Long)
}

@Database(entities = [Item::class], version = 1)
abstract class ItemDatabase : RoomDatabase() {
    abstract fun items(): ItemDao
}

fun openItems(context: Context): ItemDatabase =
    Room.databaseBuilder<ItemDatabase>(context, "items.db").setDriver(BundledSQLiteDriver()).build()
```

---

## Settings · [Ch. 18](docs/18-datastore-and-files.md)

```kotlin
val Context.prefs by preferencesDataStore("prefs")
val DARK = booleanPreferencesKey("dark")

fun Context.dark(): Flow<Boolean> = prefs.data.map { it[DARK] ?: false }
suspend fun Context.setDark(on: Boolean) { prefs.edit { it[DARK] = on } }
```

`filesDir` for what you keep, `cacheDir` for what may go.

---

## Resources and theme · [Ch. 14](docs/14-resources-and-configuration.md) · [Ch. 21](docs/21-material-theming.md)

```kotlin
@Composable
fun NoteCount(count: Int) {
    Text(
        pluralStringResource(R.plurals.note_count, count, count),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
```

`values/`, `values-fr/`, `values-night/`, `drawable/`, `raw/`, `xml/`.

---

## Permissions and results · [Ch. 24](docs/24-permissions.md) · [Ch. 25](docs/25-intents-and-deep-links.md) · [Ch. 31](docs/31-sharing-pickers-fileprovider.md)

```kotlin
@Composable
fun Buttons(onImage: (Uri) -> Unit, onCamera: (Boolean) -> Unit) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onCamera)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImage(uri)
    }
    Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Camera") }
    Button(
        onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    ) { Text("Photo") }
}

fun Context.open(url: String) = startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
```

---

## Background work · [Ch. 27](docs/27-workmanager.md) · [Ch. 28](docs/28-services-and-foreground-work.md) · [Ch. 30](docs/30-broadcasts-and-alarms.md)

| Work | Use |
|---|---|
| must be finished, some time | WorkManager |
| the user perceives it as going on | foreground service with a type |
| at a certain minute | `AlarmManager.setExactAndAllowWhileIdle` |
| a few seconds in a receiver | `goAsync()` |

```kotlin
class CheatWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}

fun enqueueCheat(context: Context) {
    val request = OneTimeWorkRequestBuilder<CheatWorker>()
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork("cheat", ExistingWorkPolicy.KEEP, request)
}
```

---

## Testing · [Ch. 22](docs/22-testing.md)

```kotlin
@RunWith(AndroidJUnit4::class)
class CounterTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `counts clicks`() {
        rule.setContent { Counter() }
        rule.onNodeWithText("Clicked 0 times").performClick()
        rule.onNodeWithText("Clicked 1 times").assertExists()
    }
}
```

---

## `adb` · [Ch. 23](docs/23-debugging-and-tooling.md)

```sh
adb logcat --pid=$(adb shell pidof com.example.notes)       # this app's log
adb shell am start -n com.example.notes/.MainActivity
adb shell am kill com.example.notes                         # process death: press home first
adb shell pm clear com.example.notes                        # delete all data
adb shell am start -a android.intent.action.VIEW -d "https://notes.example.com/note/1"
adb shell pm revoke com.example.notes android.permission.CAMERA
adb shell cmd uimode night yes
adb shell settings put system font_scale 2.0
adb shell wm size 1280x800; adb shell wm size reset
adb shell dumpsys deviceidle force-idle                     # Doze
```
