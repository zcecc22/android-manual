# 13 — Navigation

*After this chapter you can move between screens with a back stack that you own, pass arguments safely, and handle tabs, results and the back gesture.*

---

## The back stack is a list

**Navigation 3** rests on one idea: the back stack is a list in your state, and the screen shown is the one for its last element. To navigate, you change the list.

You need three artifacts and the serialization plugin:

```toml
navigation3-ui = { module = "androidx.navigation3:navigation3-ui", version = "1.2.2" }
lifecycle-viewmodel-navigation3 = { module = "androidx.lifecycle:lifecycle-viewmodel-navigation3", version = "2.11.1" }
serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version = "1.13.0" }
```

(`navigation3-ui` brings `navigation3-runtime` along.)

Each screen has a **key**, a small serializable type with its arguments:

```kotlin
@Serializable sealed interface Screen : NavKey
@Serializable data object NoteList : Screen
@Serializable data class NoteDetail(val id: Long) : Screen
@Serializable data object Settings : Screen
```

```kotlin
@Composable
fun NotesNavigation() {
    val backStack = rememberNavBackStack(NoteList)

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<NoteList> {
                ListScreen(
                    onOpen = { id -> backStack.navigate(NoteDetail(id)) },
                    onSettings = { backStack.navigate(Settings) },
                )
            }
            entry<NoteDetail> { key ->
                DetailScreen(key.id, onClose = { backStack.goBack() })
            }
            entry<Settings> { Text("Settings") }
        },
    )
}
```

- **`navigate`** and **`goBack`** are small functions of our own, from the next section. They guard against double taps.
- **`rememberNavBackStack`** saves the list. It survives rotation and process death, which is why the keys must be `@Serializable` and implement `NavKey`.
- **`entryProvider`** maps each type of key to its content. A key without an entry throws.
- **The decorators** give each entry its own saved state and its own view model store. The first is a default and has to be repeated if you pass a list.

> **Coming from web/React:** There are no URLs, unless you add them. The stack is like the browser's history, but it's yours: you can take out entries from the middle.

---

## Moves

They're list operations:

```kotlin
fun NavBackStack<NavKey>.navigate(key: NavKey) {
    if (lastOrNull() != key) add(key)               // a double tap doesn't open it twice
}

fun NavBackStack<NavKey>.replaceAll(key: NavKey) {  // after login, for example
    add(key)
    subList(0, lastIndex).clear()
}

fun NavBackStack<NavKey>.popTo(key: NavKey) {
    val index = lastIndexOf(key)
    if (index >= 0) subList(index + 1, size).clear()
}

fun NavBackStack<NavKey>.goBack() {
    if (size > 1) removeAt(lastIndex)
}
```

> ⚠️ **Gotcha:** The stack must never be empty. `NavDisplay` throws when it is. That's why `replaceAll` adds before it removes, and why `goBack` checks: a double tap on a *Close* button would otherwise remove two entries. When only one is left, `NavDisplay` doesn't handle the back gesture, and the system closes the app.

> ⚠️ **Gotcha:** Don't call `removeLast()` or `removeFirst()` on lists in Android code. Compiled against API 35 or later, they become calls to Java methods that older devices don't have, and crash there. `removeAt(lastIndex)` and `removeLastOrNull()` are safe.

Keep the stack out of the screens. Give them lambdas, `onOpen` and `onClose`. A screen that doesn't know about navigation can be previewed, tested and moved to another place.

---

## Arguments

Pass **IDs, not objects**. The detail screen loads the note from the repository and so always has the current one. It also keeps the saved state small.

```kotlin
class NoteViewModel(val id: Long, private val load: (Long) -> Flow<Note?>) : ViewModel() {
    val note = load(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun DetailScreen(id: Long, onClose: () -> Unit) {
    val model = viewModel { NoteViewModel(id, ::observeNote) }
    val note by model.note.collectAsStateWithLifecycle()
    Column {
        Text(note?.title ?: "")
        TextButton(onClick = onClose) { Text("Close") }
    }
}
```

With `rememberViewModelStoreNavEntryDecorator`, the model belongs to the entry. Opening another note gets a new model, and going back clears it.

> ⚠️ **Gotcha:** Without that decorator, `viewModel()` finds the *activity's* store. Then all the detail screens share one model, and the second note shows the first one's content.

---

## Results

A screen that returns something, such as a colour picker, has several options:

1. **Write it where both can see it.** The picker saves the note's colour, and the detail screen watches the note. Usually that's all it takes.
2. **Share a state holder**, created above the `NavDisplay`, and pass it to both entries.

There's no `setResult`. You own the composition, and ordinary Kotlin is enough.

---

## Tabs

Each tab has its own stack, and switching preserves the others:

```kotlin
@Composable
fun TabbedApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val home = rememberNavBackStack(NoteList)
    val settings = rememberNavBackStack(Settings)
    val stacks = listOf(home, settings)
    val current = stacks[tab]

    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf("Notes", "Settings").forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = {
                            if (tab == i) current.popTo(current.first())     // tapped again: back to its root
                            tab = i
                        },
                        icon = { Icon(painterResource(R.drawable.list), contentDescription = null) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        BackHandler(enabled = tab != 0 && current.size == 1) { tab = 0 }
        NavDisplay(
            backStack = current,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            onBack = { current.removeLastOrNull() },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                entry<NoteList> { ListScreen(onOpen = { home.navigate(NoteDetail(it)) }, onSettings = { tab = 1 }) }
                entry<NoteDetail> { DetailScreen(it.id, onClose = { home.goBack() }) }
                entry<Settings> { Text("Settings") }
            },
        )
    }
}
```

The convention is that back from another tab leads to the first, and from there out of the app. That's the job of the `BackHandler`.

This simple version keeps each tab's *stack*, but drops the saved state of the entries of the tab you left, since `NavDisplay` only sees one stack. To keep that too, create the decorated entries for each stack with `rememberDecoratedNavEntries` and pass the entries of the current tab to `NavDisplay`.

---

## Back

The system's back gesture shows a preview of where it leads, the *predictive back* animation. `NavDisplay` supports it without further work.

To intercept back, for example to ask about unsaved changes:

```kotlin
@Composable
fun ConfirmLeaving(unsaved: Boolean, onLeave: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    BackHandler(enabled = unsaved) { asking = true }

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Discard your changes?") },
            confirmButton = { TextButton(onClick = onLeave) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Keep editing") } },
        )
    }
}
```

`enabled` has to be right *before* the gesture starts, because the system decides then whether to show the preview. So derive it from state, and don't decide inside the lambda.

> ⚠️ **Gotcha:** `onBackPressed()` is no longer called for apps that target API 36 or higher. Old code that overrides it is silently ignored. <!-- API 36+ -->

Better than asking is not to need it: save drafts automatically.

---

## Transitions and panes

`NavDisplay` takes `transitionSpec`, `popTransitionSpec` and `predictivePopTransitionSpec` for its animations. For a single entry, pass them as metadata.

It can also show more than one entry at a time. A **scene strategy** decides from the window's size whether list and detail appear side by side. Chapter 33 does that. A dialog as a destination works by the same means, with `DialogSceneStrategy`.

---

## Rules of thumb

- Keys are small and serializable, and carry IDs.
- Navigation is a change to a list. Guard against double taps, and never empty it.
- Screens get lambdas. Only the top level knows the stack.
- Always install the view model store decorator.
- Save rather than ask, when the user goes back.
