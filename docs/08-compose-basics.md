# 08 — Compose basics

*After this chapter you can build a screen from composable functions, split it into pieces that can be reused, and see it in a preview.*

---

## Composable functions

A composable describes a piece of UI for the data it's given:

```kotlin
@Composable
fun NoteCard(title: String, body: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
```

- It returns nothing. By calling `Text`, it adds a text to the UI at that place.
- Its name is a noun in `UpperCamelCase`, since it stands for a thing.
- It can only be called from another composable. That's what `@Composable` means: the compiler adds a hidden parameter that keeps track of where in the tree you are.
- Ordinary Kotlin does the rest: `if` to show something conditionally, `for` to repeat it.

```kotlin
@Composable
fun NoteList(notes: List<Note>) {
    Column {
        if (notes.isEmpty()) {
            Text("No notes yet")
        }
        for (note in notes) {
            NoteCard(note.title, note.body)
        }
    }
}
```

> **Coming from web/React:** Function components, with a compiler in place of JSX. No virtual DOM is compared. Compose records which functions read which state and reruns those. There's no `className`: layout and looks come from parameters and modifiers.

---

## The UI is a function of state

You never change a text on the screen. You change the state, and the functions that read it run again. This is called **recomposition**:

```kotlin
@Composable
fun Counter() {
    var count by remember { mutableIntStateOf(0) }
    Button(onClick = { count++ }) {
        Text("Tapped $count times")
    }
}
```

`mutableIntStateOf` creates an observable value, and `remember` keeps it between runs. Chapter 09 is about nothing else.

What follows from this is a rule for what you may do in a composable. It can run at any time, in any order, many times per second, or be skipped. So:

- **No side effects.** Don't write to a database, start a request or change a variable outside. That belongs into event handlers such as `onClick`, or into effects (chapter 16).
- **No expensive work.** Sorting ten thousand elements happens in the view model.

```kotlin
var renders = 0

@Composable
fun Bad(notes: List<Note>) {
    renders++                                     // side effect, runs who knows how often
    val sorted = notes.sortedBy { it.title }      // done again at each recomposition
    Text("${sorted.size} notes")
}
```

---

## State down, events up

Give a composable the data it shows, and functions to call when something happens. Then it knows nothing about where the data comes from, and you can reuse, preview and test it:

```kotlin
@Composable
fun NoteRow(
    note: Note,
    onOpen: () -> Unit,
    onDoneChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().clickable(onClick = onOpen).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = note.done, onCheckedChange = onDoneChange)
        Text(note.title, Modifier.weight(1f))
    }
}
```

The checkbox doesn't check itself. It shows `note.done`, and reports that the user wants a different value. If `onDoneChange` does nothing, the box stays as it is.

The parameters follow an order that the libraries use as well: required data and callbacks, then `modifier`, then other optional ones, and a content lambda last.

> ⚠️ **Gotcha:** Every composable that draws something should take a `modifier: Modifier = Modifier`, and pass it on to its *outermost* element, once. Without it, callers can't give it a size, a position or a test tag.

---

## Slots

To let the caller decide what goes inside, take a composable lambda:

```kotlin
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            action?.invoke()
        }
        content()
    }
}

@Composable
fun Example() {
    Section("Today", action = { TextButton(onClick = {}) { Text("All") } }) {
        Text("Buy milk")
        Text("Call Bob")
    }
}
```

Material's components are built that way. A `Button` takes any content, not a label string.

---

## Material components

The Material 3 library has the usual parts. `Scaffold` arranges the big ones:

```kotlin
@Composable
fun NotesScreen(notes: List<Note>, onAdd: () -> Unit, onOpen: (Long) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Notes") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(painterResource(R.drawable.add), contentDescription = "Add note")
            }
        },
    ) { innerPadding ->
        LazyColumn(contentPadding = innerPadding) {
            items(notes, key = { it.id }) { note ->
                NoteRow(note, onOpen = { onOpen(note.id) }, onDoneChange = {})
            }
        }
    }
}
```

> ⚠️ **Gotcha:** `Scaffold` passes `innerPadding` to its content: the space taken up by the bars, including the system's. If you ignore it, the first rows are hidden under the top bar.

Icons are vector drawables. Choose one from [Material Symbols](https://fonts.google.com/icons), export it for Android, and put the XML file into `res/drawable`. The old `material-icons` artifacts are no longer updated.

What there is to choose from:

| Need | Component |
|---|---|
| Main action | `Button`, `FloatingActionButton` |
| Lesser actions | `FilledTonalButton`, `OutlinedButton`, `TextButton`, `IconButton` |
| Containers | `Card`, `Surface`, `ListItem` |
| Input | `TextField`, `Checkbox`, `Switch`, `RadioButton`, `Slider` |
| Choice | `FilterChip`, `SegmentedButton`, `DropdownMenu` |
| Feedback | `Snackbar`, `LinearProgressIndicator`, `CircularProgressIndicator` |
| Interruptions | `AlertDialog`, `ModalBottomSheet` |
| Navigation | `TopAppBar`, `NavigationBar`, `NavigationRail` |

Dialogs are state as well. You don't "open" one, you compose it while a condition holds:

```kotlin
@Composable
fun DeleteButton(onDelete: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }

    TextButton(onClick = { asking = true }) { Text("Delete") }

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Delete this note?") },
            confirmButton = {
                TextButton(onClick = { asking = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) { Text("Cancel") }
            },
        )
    }
}
```

---

## Previews

A function without parameters, or with defaults for all of them, can be shown in the IDE:

```kotlin
@Preview(showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Large text", fontScale = 2f, showBackground = true)
@Composable
private fun NoteRowPreview() {
    NotesTheme {
        NoteRow(Note(1, "Buy milk"), onOpen = {}, onDoneChange = {})
    }
}
```

`@PreviewLightDark`, `@PreviewFontScale` and `@PreviewScreenSizes` cover the common combinations.

A preview has no view model, no database and no network. A composable that insists on those can't be previewed, which is one more reason to pass in plain data. So each screen usually has two functions: `NotesRoute`, which gets the view model, and `NotesScreen`, which only draws (chapter 12).

---

## Passing things implicitly

Some values are needed everywhere: the theme, the context, the density. They're provided by a **CompositionLocal** and read with `.current`:

```kotlin
@Composable
fun VersionLabel() {
    val context = LocalContext.current
    Text(context.packageName, color = MaterialTheme.colorScheme.outline)
}
```

You can define your own. Resist. A dependency that isn't in the parameter list is one that callers don't know about. Themes are about the only good use.

---

## Rules of thumb

- Composables take data and callbacks. They don't fetch and they don't store.
- No side effects in the body.
- `modifier: Modifier = Modifier` on everything that draws, applied once, to the outermost element.
- Use the padding that `Scaffold` gives you.
- Dialogs, menus and sheets are an `if` on some state.
- If you can't preview it, it knows too much.
