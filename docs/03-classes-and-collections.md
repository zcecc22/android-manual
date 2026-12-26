# 03 — Classes, data and sealed types, collections

*After this chapter you can model an app's data and states with Kotlin's class types, and transform lists of them.*

---

> **If you've used Kotlin before**, new in this area:
>
> - Data classes can be destructured **by name**: `(val id, val title) = note`. By position it's `val [a, b] = pair`. <!-- Kotlin 2.5+ -->
> - A property can have an explicit **backing field**, `val state: StateFlow<S> field = MutableStateFlow(...)`, which ends the `_state` and `state` pairs. <!-- Kotlin 2.4+ -->
> - `data object`, and `entries` instead of `values()` for enums. <!-- Kotlin 1.9+ -->
> - `Uuid` in the standard library. <!-- Kotlin 2.4+ -->

---

## Classes

The primary constructor is part of the header. `val` or `var` in front of a parameter makes it a property:

```kotlin
class Counter(val name: String, start: Int = 0) {
    var value = start
        private set                      // others can read it, only the class can write

    val isZero: Boolean
        get() = value == 0               // computed on each access

    fun increment() { value++ }
}

val counter = Counter("clicks")
counter.increment()
counter.value          // => 1
counter.isZero         // => false
```

No `new`, no getters and setters. `counter.value` always goes through the property's accessor.

Classes and functions are final unless marked `open`. You'll extend a few platform classes, such as `ComponentActivity`, and hardly any of your own:

```kotlin
interface Clickable { fun click() }

open class Screen(val title: String) {
    open fun onOpen() {}
}

class Settings : Screen("Settings"), Clickable {
    override fun onOpen() { println("opening $title") }
    override fun click() {}
}

Settings().onOpen()
// prints: opening Settings
```

When something else sets a property after construction, such as a test's setup method, `lateinit var db: Database` spares you the `null`. Reading it too early throws.

`internal` means visible in the same Gradle module, `private` at the top level means visible in the same file.

> **More depth:** [Classes and objects](https://github.com/zcecc22/kotlin-manual/blob/main/docs/06-classes-and-objects.md).

---

## Objects

`object` declares a class with exactly one instance. A `companion object` holds what belongs to a class rather than to an instance:

```kotlin
class Reminder private constructor(val minutes: Int) {
    companion object {
        const val MAX_MINUTES = 60
        fun ofHours(h: Int) = Reminder(h * MAX_MINUTES)
    }
}

Reminder.ofHours(2).minutes       // => 120
```

An `object : Type { ... }` expression makes an anonymous implementation, for callback interfaces with several functions. If the interface has a single function, a lambda is enough.

---

## Data classes

For values. You get `equals`, `hashCode`, `toString` and `copy`:

```kotlin
data class Note(val id: Long, val title: String, val done: Boolean = false)

val note = Note(1, "Buy milk")
val updated = note.copy(done = true)

updated                             // => Note(id=1, title=Buy milk, done=true)
note == Note(1, "Buy milk")         // => true

(val title, val finished = done) = updated
"$title: $finished"                 // => "Buy milk: true"
```

Make every property a `val`, and change things by copying. Compose compares old and new values to decide what to redraw (chapter 09), and that only works if the old one hasn't been modified.

---

## Enum and sealed types

An `enum` is a fixed set of values. A `sealed interface` is a fixed set of *types*, each with its own data:

```kotlin
enum class SortOrder(val label: String) {
    NEWEST("Newest first"),
    TITLE("By title"),
}

SortOrder.entries.map { it.label }       // => [Newest first, By title]
SortOrder.valueOf("TITLE")               // => TITLE

sealed interface Result {
    data class Saved(val id: Long) : Result
    data class Rejected(val reason: String) : Result
    data object Offline : Result
}

fun message(r: Result) = when (r) {
    is Result.Saved -> "Saved as ${r.id}"
    is Result.Rejected -> r.reason
    Result.Offline -> "You're offline"
}

message(Result.Saved(7))                 // => "Saved as 7"
```

This is how you'll describe what a screen shows, what a user can do and what a repository returns. Prefer it to a class with three nullable fields and two booleans.

> **More depth:** [Data, enum, sealed and value classes](https://github.com/zcecc22/kotlin-manual/blob/main/docs/07-data-enum-sealed-value-classes.md).

---

## Delegated properties

`by` hands a property's reads and writes to another object. Two kinds matter here:

```kotlin
class Expensive { init { println("created") } }

val expensive by lazy { Expensive() }      // created on first use
expensive.hashCode() == expensive.hashCode()   // => true
// prints: created
```

The other is Compose state: `var text by remember { mutableStateOf("") }` (chapter 09). It lets you write `text` instead of `text.value`.

---

## Collections

`listOf`, `setOf` and `mapOf` give read-only collections. The `mutable...` versions can change:

```kotlin
val prices = mapOf("milk" to 1.2, "bread" to 2.5)
prices["milk"]                     // => 1.2
prices["eggs"] ?: 0.0              // => 0.0

val cart = mutableListOf("milk")
cart += "bread"
cart                               // => [milk, bread]
```

`+` on a read-only list makes a new list. That's what you want for UI state:

```kotlin
val items = listOf("milk")
val more = items + "bread"
items                              // => [milk]
more - "milk"                      // => [bread]
```

> ⚠️ **Gotcha:** *Read-only* isn't *immutable*. A `List` may be a `MutableList` that somebody else still changes. If you hand such a list to Compose, the screen won't update when it changes. Pass a new list, or a copy with `toList()`.

The operations you'll use every day:

```kotlin
val notes = listOf(Note(1, "Milk"), Note(2, "Call Bob", done = true), Note(3, "Bread"))

notes.filter { !it.done }.map { it.title }          // => [Milk, Bread]
notes.sortedBy { it.title }.first().title           // => "Bread"
notes.firstOrNull { it.id == 9L }                   // => null
notes.any { it.done }                               // => true
notes.count { it.done }                             // => 1
notes.groupBy { it.done }.mapValues { it.value.size }   // => {false=2, true=1}
notes.associateBy { it.id }[3]?.title               // => "Bread"
notes.joinToString { it.title }                     // => "Milk, Call Bob, Bread"
```

Updating one element of an immutable list, the pattern behind every checkbox:

```kotlin
fun List<Note>.toggled(id: Long) = map { if (it.id == id) it.copy(done = !it.done) else it }

notes.toggled(1).count { it.done }                  // => 2
notes.count { it.done }                             // => 1
```

> **More depth:** [Collections and sequences](https://github.com/zcecc22/kotlin-manual/blob/main/docs/09-collections-and-sequences.md).

---

## Generics, briefly

`List<Note>` is a list of notes. You'll mostly use generic types rather than write them:

```kotlin
fun <T> List<T>.second(): T? = getOrNull(1)

listOf("a", "b").second()          // => "b"
```

In Android APIs you'll see calls like `entry<Home> { }` or `viewModel<NotesViewModel>()`. The function is given a type and can use it at runtime, because it's `inline` with a `reified` parameter.

> **More depth:** [Generics and variance](https://github.com/zcecc22/kotlin-manual/blob/main/docs/18-generics.md).

---

## Annotations

An annotation is a note to a tool: `@Composable` to the Compose compiler, `@Serializable` to the serialization plugin, `@Entity` to Room. Each of these generates code when you build. So if you forget the plugin in the Gradle file, the annotation compiles and nothing happens (chapter 06).

Three details that you'll come across:

- **`Note::class`** refers to the class itself, as an argument: `entities = [Note::class]`. Java APIs want `Note::class.java`.
- **`@OptIn(ExperimentalX::class)`** says that you accept an API which may still change. Without it, using one doesn't compile.
- **`@param:`**, **`@field:`** and **`@get:`** in front of an annotation say which part of a property is meant. JUnit rules need `@get:Rule`.

---

## Rules of thumb

- `data class` with `val`s for data, `copy` for changes.
- `sealed interface` for alternatives, `when` to handle them.
- Read-only lists everywhere outside a function's own body.
- Replace elements with `map`, don't modify them.
- Hardly ever `open`, and prefer interfaces to base classes.
