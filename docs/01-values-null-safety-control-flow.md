# 01 — Values, null safety and control flow

*After this chapter you can read and write the Kotlin that sits inside every function of an Android app: variables, strings, `null`, `if` and `when`.*

---

This is the first of four chapters on the Kotlin that the rest of the manual uses. If you know current Kotlin, skip to [chapter 05](05-orientation.md).

> **If you've used Kotlin before**, these are the changes worth knowing about in this area:
>
> - `0..<n` is the half-open range. It has replaced `until`. <!-- Kotlin 1.9+ -->
> - `when` branches can have a guard: `is Loaded if items.isEmpty() ->`. <!-- Kotlin 2.2+ -->
> - Smart casts are much better: they work through local `val`s, `||` and inlined lambdas. <!-- Kotlin 2.0+ -->
> - The compiler warns when you ignore a result that matters. `val _ = f()` says you meant to. <!-- Kotlin 2.5+ -->

---

## Values and variables

`val` can't be reassigned, `var` can. The type comes after the name, and is usually inferred:

```kotlin
val title = "Shopping"
var taps: Int = 0
taps += 1

taps           // => 1
```

Use `val` until the compiler complains. In Compose this matters more than elsewhere, because an ordinary `var` isn't observed by the UI (chapter 09).

The basic types are `Int`, `Long`, `Float`, `Double`, `Boolean`, `Char` and `String`. There's no implicit conversion between numbers:

```kotlin
val width = 100
val ratio = 0.5f                 // f makes a Float, which graphics code uses a lot

width * ratio                    // => 50.0
width.toLong() + 1L              // => 101
7 / 2                            // => 3
"42".toIntOrNull()               // => 42
"4x".toIntOrNull()               // => null
```

Strings interpolate with `$`. `==` compares contents:

```kotlin
val count = 1
"You have $count item(s) in ${title.uppercase()}"   // => "You have 1 item(s) in SHOPPING"
title == "Shop" + "ping"                             // => true
```

`===` compares references, and you'll rarely want it.

> **More depth:** [Values and types](https://github.com/zcecc22/kotlin-manual/blob/main/docs/02-values-and-types.md) in the Kotlin manual.

---

## Null safety

A type doesn't include `null` unless you say so with `?`. The compiler won't let you use a nullable value until you've dealt with the `null`:

```kotlin
val note: String? = null

note.length          // Does not compile: unsafe call on receiver of nullable type 'String?'
note?.length         // => null
note?.length ?: 0    // => 0
```

- `?.` calls, or gives `null`.
- `?:` (the *Elvis operator*) supplies a value for `null`. Its right side can also be `return` or `throw`.

After a check, the compiler treats the value as non-null. This is a *smart cast*:

```kotlin
fun describe(note: String?): String {
    if (note == null) return "nothing"
    return "${note.length} characters"
}

fun firstWord(note: String?): String {
    val text = note ?: return ""
    return text.substringBefore(' ')
}

describe("milk")             // => "4 characters"
firstWord("oat milk")        // => "oat"
```

Smart casts don't work on a mutable property, because it could change in between. Copy it into a local `val` first.

`!!` says "I know better" and throws `NullPointerException` if you don't. In an app, that's a crash. Avoid it.

> ⚠️ **Gotcha:** Much of the Android platform is written in Java. Where it lacks annotations, the compiler can't tell whether `null` is possible, and lets you do as you please. When a value comes from the platform and the documentation says "may be null", write the type with `?` yourself.

> **More depth:** [Null safety](https://github.com/zcecc22/kotlin-manual/blob/main/docs/03-null-safety.md).

---

## `if` and `when` are expressions

They produce values, so you seldom declare a variable first and fill it in later. There's no `?:` ternary, because `if` does the job:

```kotlin
val label = if (count == 1) "item" else "items"
label          // => "item"
```

`when` is a `switch` without fall-through that also takes ranges, types and conditions:

```kotlin
fun batteryText(percent: Int): String = when (percent) {
    0 -> "empty"
    in 1..15 -> "low"
    100 -> "full"
    else -> "$percent %"
}

batteryText(9)      // => "low"
```

With `is`, it tests types, and smart-casts in the branch. If the possible types are known, the compiler insists that you handle all of them. You'll write this in nearly every screen:

```kotlin
sealed interface UiState {
    data object Loading : UiState
    data class Loaded(val items: List<String>) : UiState
    data class Failed(val message: String) : UiState
}

fun headline(state: UiState): String = when (state) {
    UiState.Loading -> "Loading"
    is UiState.Loaded if state.items.isEmpty() -> "Nothing here yet"
    is UiState.Loaded -> "${state.items.size} items"
    is UiState.Failed -> state.message
}

headline(UiState.Loaded(emptyList()))         // => "Nothing here yet"
headline(UiState.Loaded(listOf("a", "b")))    // => "2 items"
```

There's no `else` there, on purpose. When you add a fourth state, every such `when` stops compiling until you handle it.

`sealed`, `data object` and `data class` come in chapter 03.

To convert without a test there's `as`, which throws if you're wrong, and `as?`, which gives `null`:

```kotlin
val value: Any = "text"
value as? Int          // => null
value as Int           // Throws: ClassCastException
```

> **More depth:** [Control flow](https://github.com/zcecc22/kotlin-manual/blob/main/docs/04-control-flow.md).

---

## Loops

```kotlin
for (i in 0..<3) print("$i ")
for (name in listOf("Ada", "Bob")) print("$name ")
for ((i, name) in listOf("Ada", "Bob").withIndex()) print("$i=$name ")
// prints: 0 1 2 Ada Bob 0=Ada 1=Bob
```

`repeat(3) { ... }` runs a block three times. `while`, `break` and `continue` work as you'd expect. Most loops that build a new list are better written with `map` and `filter` (chapter 03).

---

## Exceptions

`try` is an expression as well, and there are no checked exceptions:

```kotlin
val port = try {
    "80a".toInt()
} catch (e: NumberFormatException) {
    80
}
port          // => 80
```

Files and streams have to be closed, whatever happens. `use` does that at the end of its block:

```kotlin
"a\nb".reader().use { it.readText().length }      // => 3
```

Since nothing in a signature tells you that a function throws, read the documentation of anything that does I/O. An exception that nobody catches ends the app.

Two functions check assumptions. `require(...)` throws `IllegalArgumentException` for bad arguments, and `check(...)` throws `IllegalStateException` for a bad state:

```kotlin
fun setVolume(percent: Int) {
    require(percent in 0..100) { "percent out of range: $percent" }
}

setVolume(120)     // Throws: IllegalArgumentException: percent out of range: 120
```

> **More depth:** [Errors](https://github.com/zcecc22/kotlin-manual/blob/main/docs/10-errors.md).

---

## Rules of thumb

- `val` first, `var` when you must.
- Deal with `null` once, at the top of the function, with `?: return`.
- Never `!!`.
- Use `if` and `when` as values.
- No `else` in a `when` over your own sealed types.
