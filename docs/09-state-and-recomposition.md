# 09 — State and recomposition

*After this chapter you can decide where a piece of state lives and how it's remembered, and explain why something on the screen does or doesn't update.*

---

## Observable state

Compose redraws when **state it has read** changes. An ordinary variable isn't observed:

```kotlin
@Composable
fun Broken() {
    var count = 0                                    // reset on each run, and nobody is told
    Button(onClick = { count++ }) { Text("$count") } // always shows 0
}

@Composable
fun Working() {
    var count by remember { mutableIntStateOf(0) }
    Button(onClick = { count++ }) { Text("$count") }
}
```

Two things are at work, and you need both:

- **`mutableStateOf`** makes a holder that Compose watches. Reading it subscribes the current function, writing it triggers those that have subscribed.
- **`remember`** keeps the holder from one run to the next. Without it, you'd get a new one each time.

`by` lets you use the value as if it were a variable. Without it, you write `count.value`. For numbers, `mutableIntStateOf`, `mutableLongStateOf` and `mutableFloatStateOf` avoid boxing.

> **Coming from web/React:** `useState`, but the state is an object that tracks its readers, not a slot that reruns the whole component. A child that reads the value reruns alone, without its parent. And no dependency arrays: what's read is recorded.

---

## How long it lives

| | Recomposition | Rotation | Process death | For |
|---|---|---|---|---|
| `remember` | ✓ | – | – | animations, open menus, caches |
| `retain` | ✓ | ✓ | – | expensive objects that can't be saved |
| `rememberSaveable` | ✓ | ✓ | ✓ | input, selections, expanded or not |
| `rememberSerializable` | ✓ | ✓ | ✓ | the same, for your `@Serializable` types |
| `ViewModel` | ✓ | ✓ | – | screen state and logic (chapter 12) |

`rememberSaveable` handles primitives, strings, and lists and maps of these. When in doubt, use it. The user has typed something, and it should still be there.

`remember` takes **keys**. When one of them changes, the value is computed again:

```kotlin
@Composable
fun Summary(notes: List<Note>, query: String) {
    val hits = remember(notes, query) { notes.filter { query in it.title } }
    Text("${hits.size} of ${notes.size}")
}
```

> ⚠️ **Gotcha:** `remember { mutableStateOf(note.title) }` without a key takes the initial value once. When the composable is later called with another note, it still shows the old title. Write `remember(note.id) { ... }`, or don't copy the parameter into state at all.

---

## Where it lives: hoisting

State belongs to the lowest common parent of everything that reads or changes it. Moving it up there is called *hoisting*, and it turns a component that owns state into one that's controlled from outside:

```kotlin
@Composable
fun SearchableNotes(notes: List<Note>) {
    var onlyOpen by rememberSaveable { mutableStateOf(false) }

    Column {
        OpenFilter(onlyOpen, onChange = { onlyOpen = it })
        for (note in notes) if (!onlyOpen || !note.done) Text(note.title)
    }
}

@Composable
fun OpenFilter(checked: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(selected = checked, onClick = { onChange(!checked) }, label = { Text("Open only") })
}
```

- State that only concerns the UI, such as an open menu, stays in the composable.
- State that logic needs, or that comes from data, goes into the view model.

**Don't store what you can compute.** With `notes` and `onlyOpen`, a third state `visibleNotes` could only ever go wrong.

---

## What runs again

When a state changes, Compose reruns the *smallest* functions that read it. And in those, a call whose parameters are all unchanged is **skipped**:

```kotlin
val log = mutableListOf<String>()

@Composable
fun Parent() {
    var count by remember { mutableIntStateOf(0) }
    log += "parent"
    Column {
        Button(onClick = { count++ }) { log += "label"; Text("Add") }
        Child("fixed")
        ShowCount { count }
    }
}

@Composable
fun Child(text: String) { log += "child"; Text(text) }

@Composable
fun ShowCount(count: () -> Int) { log += "count"; Text("Count ${count()}") }
```

After the first composition, the log is `parent, label, child, count`. After a click, only `count` is added. The parent creates the state but doesn't read it: it only passes a lambda. If it called `ShowCount(count)` with the value, the parent would be the reader, and would run as well.

*Unchanged* means:

- For types that Compose knows to be **stable**, equal by `equals`. That's primitives, strings, enums, lambdas and data classes whose properties are all `val`s of such types.
- For the others, the same instance. `List` is in this group, because a `MutableList` might be behind it.

So, with a list, pass the *same* list if nothing has changed. A `notes.filter { }` in the body creates a new one on each run. Put it into `remember` or into the view model.

This is a performance matter, and not one of correctness. Don't tune it before you've measured (chapter 37).

---

## Lists and maps as state

A state holder notices a new *value*, not a change inside it:

```kotlin
val names = mutableStateOf(listOf("Ada"))
names.value += "Bob"              // a new list: noticed
names.value                       // => [Ada, Bob]

val wrong = mutableStateOf(mutableListOf("Ada"))
wrong.value.add("Bob")            // same list, changed inside: nobody notices
```

Lint warns about the second one. Either keep immutable lists in a `mutableStateOf`, which is the default choice, or use the observable versions:

```kotlin
val selected = mutableStateListOf<Long>()
selected += 3L
selected.toList()                 // => [3]
```

`mutableStateMapOf` and `mutableStateSetOf` exist, too.

---

## `derivedStateOf`

For a value that's computed from state that changes much more often than the result. The classic case is a button that appears after scrolling:

```kotlin
@Composable
fun ScrollToTop(listState: LazyListState) {
    val visible by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    if (visible) Text("Back to top")
}
```

The index changes all the time, `visible` only at the threshold, and only then does anything rerun. If the result changes just as often as its input, `derivedStateOf` is pure overhead: use a plain expression.

---

## Identity

Compose identifies a composable by **where it's called**, not by its content. In a loop it goes by position. So if you insert an element at the front, everything remembered moves on to the wrong neighbour. Give it a key:

```kotlin
@Composable
fun Rows(notes: List<Note>) {
    Column {
        for (note in notes) {
            key(note.id) { ExpandableRow(note) }
        }
    }
}

@Composable
fun ExpandableRow(note: Note) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) { Text(note.title) }
    if (open) Text(note.body)
}
```

`LazyColumn` has a `key` parameter for the same purpose (chapter 11).

And a composable that leaves the tree forgets everything. If you hide something with `if` and show it again, `remember` starts from the beginning, and so does `rememberSaveable`.

---

## Phases

Each frame has up to three phases: **composition** (which UI?), **layout** (where?) and **drawing** (how?). State that's read only in a later phase skips the earlier ones:

```kotlin
@Composable
fun Slide(offsetX: State<Int>) {
    Box(Modifier.offset { IntOffset(offsetX.value, 0) })      // read during layout
}
```

`Modifier.offset(x.dp)` takes a value and so is read in composition: a full recomposition for each frame of an animation. The version with a lambda costs a new layout only. When something changes at every frame, use the lambda versions, `offset { }` and `graphicsLayer { }`.

---

## When it doesn't update

In the order of likelihood:

1. The variable isn't state. Use `mutableStateOf`.
2. There's state, but no `remember`.
3. A mutable list, or an object with a `var`, was modified in place.
4. A `remember` lacks a key, and holds an old value.
5. A `StateFlow` was read with `.value` instead of being collected (chapter 12).

---

## Rules of thumb

- `rememberSaveable` for everything the user did, `remember` for the rest.
- Keep state as low as possible, and as high as necessary.
- One source for each fact. Compute the rest.
- Immutable data in state, replaced as a whole.
- A key for every `remember` that depends on a parameter, and for all repeated items.
- Pass a lambda for values that change at every frame.
