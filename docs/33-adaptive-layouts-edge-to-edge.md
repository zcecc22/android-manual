# 33 — Adaptive layouts and edge-to-edge

*After this chapter you can build one UI that suits a phone, a foldable, a tablet and a desktop window, and that treats the system bars and the keyboard properly.*

---

## No more fixed sizes

An Android window can have any size, and change it while the app is running: split screen, unfolding, desktop windowing. Locking the orientation or the size no longer works on large screens (chapter 14). <!-- API 37+ -->

So never ask *"is this a tablet?"*. Ask **"how much room do I have right now?"**

---

## Window size classes

The library `androidx.compose.material3.adaptive:adaptive` classifies the window:

| Width | From | Typical |
|---|---|---|
| compact | – | phone, upright |
| medium | 600 dp | small tablet, unfolded foldable |
| expanded | 840 dp | tablet, desktop window |
| large, extra-large | 1200, 1600 dp | big desktop windows |

```kotlin
@Composable
fun NotesLayout(list: @Composable () -> Unit, detail: @Composable () -> Unit) {
    val sizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    if (sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)) {
        Row {
            Box(Modifier.width(360.dp)) { list() }
            Box(Modifier.weight(1f)) { detail() }
        }
    } else {
        list()
    }
}
```

Read the class once, at the top, and pass on what follows from it, for example `showDetail: Boolean`. If every component decides for itself, the result won't fit together.

Height matters as well. A phone on its side is wide, but low: `isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)`.

---

## Navigation that adapts

A bar at the bottom for narrow windows, a rail at the side for wide ones. `NavigationSuiteScaffold` chooses:

```kotlin
enum class Tab(val label: String, val icon: Int) {
    NOTES("Notes", R.drawable.list),
    SEARCH("Search", R.drawable.search),
    SETTINGS("Settings", R.drawable.settings),
}

@Composable
fun AdaptiveApp() {
    var tab by rememberSaveable { mutableStateOf(Tab.NOTES) }
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            for (t in Tab.entries) {
                item(
                    selected = t == tab,
                    onClick = { tab = t },
                    icon = { Icon(painterResource(t.icon), contentDescription = null) },
                    label = { Text(t.label) },
                )
            }
        },
    ) {
        Text("This is ${tab.label}")
    }
}
```

It's in `androidx.compose.material3:material3-adaptive-navigation-suite`.

---

## List and detail

With Navigation 3 (chapter 13), it takes a **scene strategy** and a label on each entry. Below a certain width you see one entry, above it two. The back stack stays the same:

```kotlin
@Serializable data object Notes : NavKey
@Serializable data class Detail(val id: Long) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ListDetailApp() {
    val backStack = rememberNavBackStack(Notes)

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        sceneStrategies = listOf(rememberListDetailSceneStrategy<NavKey>()),
        entryProvider = entryProvider {
            entry<Notes>(
                metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { Text("Choose a note") }),
            ) {
                NotesPane(
                    onOpen = { id ->
                        backStack.removeAll { it is Detail }       // replace the open one
                        backStack.add(Detail(id))
                    },
                )
            }
            entry<Detail>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                Text("Note ${key.id}")
            }
        },
    )
}
```

It comes from `androidx.compose.material3.adaptive:adaptive-navigation3`.

- When the window is made narrower, the detail stays and the list disappears. Nothing is lost.
- With both visible, a click on the list must *replace* the detail. Otherwise, the user has to go back through all the notes they've looked at.
- Highlight the open entry in the list, but only while both are visible.

There's also a `SupportingPaneSceneStrategy`, for a main view with something extra beside it.

---

## Other habits for wide windows

- **Limit the line length.** Text across 1200 dp is hard to read: `Modifier.widthIn(max = 640.dp)`.
- **Grids** adjust by themselves with `GridCells.Adaptive(minSize = 180.dp)`.
- **Buttons don't span** the entire width.
- **Mouse and keyboard**: hover, right click, shortcuts (chapter 26).
- **Drag and drop** between windows: `Modifier.dragAndDropSource` and `dragAndDropTarget`.

---

## Edge to edge

Your app draws under the system bars. `enableEdgeToEdge()` in `onCreate` makes this the same on all versions, and chooses the colour of the icons. For apps targeting API 36 it can't be turned off. <!-- API 36+ -->

Backgrounds and scrolling content *should* reach the edges. Text, buttons and touch areas shouldn't. **Insets** tell you where:

| Insets | Cover |
|---|---|
| `WindowInsets.systemBars` | status bar and navigation bar |
| `WindowInsets.ime` | the keyboard |
| `WindowInsets.displayCutout` | the camera |
| `WindowInsets.safeDrawing` | everything that may cover something |
| `WindowInsets.safeGestures` | areas with system gestures |

`Scaffold` handles them for its bars, and passes the rest to the content as `innerPadding`. For lists, use it as `contentPadding`, so that the content scrolls *through* under the navigation bar:

```kotlin
@Composable
fun EdgeToEdgeList(notes: List<String>) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Notes") }) },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        LazyColumn(contentPadding = padding, modifier = Modifier.consumeWindowInsets(padding)) {
            items(notes) { Text(it, Modifier.padding(16.dp)) }
        }
    }
}
```

(These are plain strings. A list of real notes gets a `key`, as in chapter 11.)

`consumeWindowInsets` tells the elements inside that this space has been dealt with. Without it, an `imePadding()` further in counts the navigation bar twice.

> ⚠️ **Gotcha:** A `Modifier.safeDrawingPadding()` around the whole app is the quick fix, and looks like it: empty stripes at the top and bottom.

---

## The keyboard

- `android:windowSoftInputMode="adjustResize"` in the manifest.
- `Modifier.imePadding()` on the scrolling container, or on a bar at the bottom.
- A focused text field in a scrolling container is moved into view by itself.

```kotlin
@Composable
fun ChatInput(messages: @Composable () -> Unit, input: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) { messages() }
        Box(Modifier.navigationBarsPadding().imePadding()) { input() }
    }
}
```

The padding follows the keyboard's animation, frame by frame.

---

## Testing

- `@PreviewScreenSizes` shows phone, foldable, tablet and desktop side by side.
- The *resizable* emulator switches between them at runtime.
- On any device: `adb shell wm size 1280x800; adb shell wm density 160`, and `reset` afterwards.
- Always test the *change*: open something, type, resize. State that isn't saved is lost at that moment.
- `DeviceConfigurationOverride` sets a size in a Compose test.

---

## Rules of thumb

- Ask for the space, not for the device.
- One decision per screen, at the top.
- The same back stack, whether one or two panes are visible.
- Backgrounds to the edge, content within the insets, lists with `contentPadding`.
- Resize every screen once while you're using it.
