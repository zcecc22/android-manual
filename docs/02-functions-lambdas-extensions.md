# 02 — Functions, lambdas and extensions

*After this chapter you can read Compose code without wondering which part is the language and which part is the library.*

---

> **If you've used Kotlin before**, new in this area:
>
> - *Context parameters*, `context(x: X) fun f()`, are stable. They pass something along implicitly. <!-- Kotlin 2.4+ -->
> - `break`, `continue` and `return` work inside lambdas passed to inline functions. <!-- Kotlin 2.2+ -->

---

## Functions

Functions can stand on their own in a file, no class needed:

```kotlin
fun greeting(name: String, excited: Boolean = false): String {
    val end = if (excited) "!" else "."
    return "Hello, $name$end"
}

fun square(x: Int): Int = x * x

greeting("Ada")                       // => "Hello, Ada."
greeting("Ada", excited = true)       // => "Hello, Ada!"
square(7)                             // => 49
```

- Parameters can have **default values**, so there's little need for overloads.
- Any argument can be **named**. Do so for booleans, and whenever the meaning isn't obvious.
- A function that is one expression can be written with `=`.
- A function without a result returns `Unit`, which you leave out.

A parameter marked `vararg` takes any number of arguments, and `*` passes an existing array to it:

```kotlin
fun total(vararg prices: Int): Int = prices.sum()

val known = intArrayOf(3, 4)
total(1, 2)            // => 3
total(1, *known)       // => 8
```

Compose leans on defaults and names heavily. `Text` has around twenty parameters, and you name the two you need.

> **More depth:** [Functions and lambdas](https://github.com/zcecc22/kotlin-manual/blob/main/docs/05-functions-and-lambdas.md).

---

## Lambdas

A lambda is a function as a value, in braces. Its type is written `(Parameters) -> Result`:

```kotlin
val double: (Int) -> Int = { x -> x * 2 }
val onClick: () -> Unit = { println("clicked") }

double(4)            // => 8
listOf(1, 2, 3).map({ x -> x * 2 })    // => [2, 4, 6]
```

The last expression is the result. There's no `return`. With a single parameter, you can leave it out and call it `it`:

```kotlin
listOf(1, 2, 3).filter { it > 1 }      // => [2, 3]
```

That example also shows the most important bit of syntax for Android. **If the last argument is a lambda, it goes outside the parentheses. If it's the only argument, the parentheses go too.** So these are the same call:

```kotlin
fun section(title: String, content: () -> Unit) {
    println("== $title")
    content()
}

section("Fruit", { println("apple") })
section("Fruit") { println("apple") }
// prints:
// == Fruit
// apple
// == Fruit
// apple
```

This is why Compose code looks like a markup language. `Column { Text("hi") }` is a call of the function `Column` with a lambda.

A lambda can use and change variables around it. If it's stored and called later, it still refers to them, which is how a click handler reaches your state, and also how things get leaked (chapter 23).

Where a function is expected, `::name` refers to an existing one:

```kotlin
listOf("a", "bc").map(String::length)     // => [1, 2]
listOf(1, 2).map(::square)                // => [1, 4]
```

> ⚠️ **Gotcha:** `onClick = save()` calls `save` right away and passes its result. You want `onClick = { save() }` or `onClick = ::save`. If the types happen to fit, the first one compiles.

---

## Extensions

You can add a function to a type you don't own. Inside, `this` is the object it's called on:

```kotlin
fun String.initials(): String = split(' ').map { it.first() }.joinToString("")

"Ada Lovelace".initials()       // => "AL"
```

It isn't really added. It's an ordinary function with a nicer call syntax, and it needs an import when it's defined in another package. **When code from a tutorial doesn't compile because `foo.bar` is unknown, the import of an extension is usually what's missing.**

A property can be an extension too. That's all there is to `16.dp`:

```kotlin
data class Dp(val value: Float)
val Int.dp: Dp get() = Dp(toFloat())

16.dp            // => Dp(value=16.0)
```

A function marked `operator` is called by a symbol. That's how `8.dp + 4.dp` works, and an operator called `invoke` lets you call an object as if it were a function: `share()` (chapter 20).

> **More depth:** [Extensions and scope functions](https://github.com/zcecc22/kotlin-manual/blob/main/docs/08-extensions-and-scope-functions.md).

---

## Lambdas with receiver

Combine the two and you get a lambda in which `this` is some object. The type is written `Receiver.() -> Result`:

```kotlin
class ListScope {
    val items = mutableListOf<String>()
    fun item(text: String) { items += text }
}

fun buildItems(content: ListScope.() -> Unit): List<String> {
    val scope = ListScope()
    scope.content()
    return scope.items
}

buildItems {
    item("milk")          // this.item("milk"), and `this` is a ListScope
    item("bread")
}
// => [milk, bread]
```

`LazyColumn { item { } }` works like this. So do Gradle files, and `Row { Modifier.weight(1f) }`: `weight` only exists inside a `Row` or `Column`, because it's defined on `RowScope` and `ColumnScope`.

> ⚠️ **Gotcha:** When a function such as `weight`, `align` or `item` is "unresolved", you're probably outside the lambda that provides it, for instance because you moved code into a function of its own. Declare the new function as an extension: `fun RowScope.Cell() { ... }`.

> **More depth:** [Receivers, DSLs and context parameters](https://github.com/zcecc22/kotlin-manual/blob/main/docs/19-receivers-dsls-context.md).

---

## Scope functions

Five small functions from the standard library run a lambda on an object. You'll see these all the time:

```kotlin
class Request { var url = ""; var timeout = 0; override fun toString() = "$url ($timeout s)" }

val request = Request().apply {      // configure an object, returns the object
    url = "example.com"
    timeout = 10
}
request                              // => example.com (10 s)

val name: String? = "ada"
name?.let { it.uppercase() }         // => "ADA"     transform if not null, returns the result

request.also { println("sending $it") }     // side effect in passing, returns the object
// prints: sending example.com (10 s)
```

| | Object is `this` | Object is `it` |
|---|---|---|
| Returns the object | `apply` | `also` |
| Returns the lambda's result | `run`, `with(x)` | `let` |

One at a time is helpful. Nested, they're a riddle.

---

## Returning from a lambda

`return` leaves the enclosing *function*, and is only allowed if the lambda is inlined, as with `forEach`, `map` and `let`. To leave only the lambda, use a label:

```kotlin
fun printPositive(numbers: List<Int>) {
    numbers.forEach {
        if (it < 0) return@forEach        // next element
        print("$it ")
    }
    println("done")
}

printPositive(listOf(1, -2, 3))
// prints: 1 3 done
```

Event handlers aren't inlined. In `onClick = { ... }` a bare `return` doesn't compile, and `return@Button` does what you want. Compose layouts such as `Column` are inlined.

---

## Rules of thumb

- Name arguments whenever you'd otherwise have to look up what they mean.
- A trailing lambda goes outside the parentheses.
- `{ save() }` or `::save` for a callback, never `save()`.
- `apply` to configure, `?.let` to transform a non-null value. Beyond that, a local `val` is usually clearer.
- An unresolved function that clearly exists is a missing import or a missing scope.
