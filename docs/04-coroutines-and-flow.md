# 04 — Coroutines and Flow

*After this chapter you can read and write asynchronous Kotlin: functions that wait without blocking, work that's cancelled with its owner, and values that change over time.*

---

> **If you've used Kotlin before**, new in this area:
>
> - An explicit backing field exposes a `MutableStateFlow` as a read-only `StateFlow` in one declaration. <!-- Kotlin 2.4+ -->
> - Passing a `Job()` to `launch` or `async` is deprecated, because it breaks the link to the parent. <!-- coroutines 1.11+ -->
> - `Duration` and `kotlin.time.Instant` are in the standard library: `delay(300.milliseconds)`. <!-- Kotlin 2.3+ -->

---

## Why

An Android app draws its UI on one thread, the *main thread*. If you block it for long, the screen freezes. Blocking it for about five seconds with input pending gets you the "isn't responding" dialog. So reading a file or calling a server must happen elsewhere, and the result has to come back.

Coroutines let you write that as if it were sequential.

---

## Suspending functions

A `suspend` function can pause without blocking its thread, and continue later:

```kotlin
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

suspend fun loadTitle(id: Int): String {
    delay(100.milliseconds)           // pauses the coroutine, the thread is free meanwhile
    return "Note $id"
}

suspend fun loadBoth(): String {
    val a = loadTitle(1)
    val b = loadTitle(2)              // starts after the first has finished
    return "$a, $b"
}

loadBoth()        // => "Note 1, Note 2"
```

You can only call one from another `suspend` function or from a coroutine. There's no `await` keyword. A call simply waits.

> **Coming from web/React:** It's like `async`/`await` with the `await` implied. Unlike a promise, nothing runs in the background just because you called the function. Concurrency is something you ask for.

---

## Starting a coroutine

`launch` starts one, in a **scope**. The scope decides how long it may live:

```kotlin
val scope = CoroutineScope(Dispatchers.Default)

val job = scope.launch {
    println(loadTitle(1))
}
job.join()
// prints: Note 1
```

In an app you seldom create scopes. Android gives you `viewModelScope`, `lifecycleScope` and `rememberCoroutineScope()`, which are cancelled when their owner goes away (chapter 15). That is the point: *leaving a screen stops its work.*

For concurrent work with a result, use `async` within `coroutineScope`:

```kotlin
suspend fun loadBothFaster(): String = coroutineScope {
    val a = async { loadTitle(1) }
    val b = async { loadTitle(2) }
    "${a.await()}, ${b.await()}"
}

loadBothFaster()     // => "Note 1, Note 2"
```

`coroutineScope` returns when everything inside has finished. If one part fails, the others are cancelled, and the exception reaches the caller. Nothing is left running unattended.

> **More depth:** [Coroutines](https://github.com/zcecc22/kotlin-manual/blob/main/docs/11-coroutines.md) and [Structured concurrency](https://github.com/zcecc22/kotlin-manual/blob/main/docs/12-structured-concurrency.md).

---

## Which thread?

A *dispatcher* decides. `withContext` switches for the duration of a block:

```kotlin
suspend fun readNotes(file: java.io.File): List<String> = withContext(Dispatchers.IO) {
    file.readLines()
}
```

| Dispatcher | For |
|---|---|
| `Dispatchers.Main` | UI. `viewModelScope` uses it, so your code starts here |
| `Dispatchers.IO` | blocking calls: files, sockets |
| `Dispatchers.Default` | CPU work: sorting a big list, decoding |

The convention is that a `suspend` function is safe to call from the main thread. Whoever blocks does the switching, as `readNotes` does. Callers needn't think about it.

---

## Cancellation and errors

Cancelling makes the current suspension point throw `CancellationException`. Clean up with `finally`, and otherwise leave that exception alone:

```kotlin
val slow = scope.launch {
    try {
        delay(10.seconds)
    } finally {
        println("stopped")
    }
}
delay(50.milliseconds)
slow.cancelAndJoin()
// prints: stopped
```

> ⚠️ **Gotcha:** `catch (e: Exception)` around a suspending call also catches the cancellation, and so does `runCatching`. The coroutine then carries on after it was told to stop. Catch specific types such as `IOException`.

An exception that isn't caught in a `launch` crashes the app, so handle expected failures inside.

A timeout is one more function: `withTimeout(5.seconds) { ... }` throws, and `withTimeoutOrNull` returns `null`.

---

## Flow: several values over time

A `suspend` function returns once. A `Flow` delivers any number of values, for instance the contents of a table each time it changes:

```kotlin
fun ticks(n: Int): Flow<Int> = flow {
    for (i in 1..n) {
        delay(10.milliseconds)
        emit(i)
    }
}

ticks(3).map { it * 10 }.collect { print("$it ") }
println()
// prints: 10 20 30
```

A flow like this is *cold*. The block runs when somebody calls `collect`, and once for each collector. `collect` suspends until the flow ends, which for a database query is never. So start it in a coroutine of its own.

The operators have familiar names, `map`, `filter`, `take`, plus some for time: `debounce`, `distinctUntilChanged`, and `flatMapLatest`, which drops the work for an old value when a new one arrives. `combine` merges the latest values of several flows. `catch` handles errors from above it.

> **More depth:** [Flow](https://github.com/zcecc22/kotlin-manual/blob/main/docs/13-flow.md).

---

## StateFlow: a value that can be watched

A `StateFlow` always has a current value, and tells its collectors when it changes. It's the usual link between logic and UI (chapter 12):

```kotlin
class Timer {
    val seconds: StateFlow<Int>
        field = MutableStateFlow(0)

    fun tick() = seconds.update { it + 1 }
}

val timer = Timer()
timer.tick()
timer.tick()
timer.seconds.value        // => 2
```

Outside the class, `seconds` is a read-only `StateFlow`. Inside, it's the `MutableStateFlow`. In older code you'll see the same with two properties, `_seconds` and `seconds`.

Two things to know:

- **It keeps only the latest value.** A slow collector skips the ones in between. That's right for state, and wrong for events that must all be seen.
- **Setting an equal value does nothing.** If you modify a list inside the state and set it again, nobody is told. Set a new list.

Use `update { }` rather than `value = value + 1`. It's safe when several coroutines do it at the same time.

`stateIn` turns a cold flow into a `StateFlow` that's kept up to date in a scope. You'll use that in chapter 12.

> **More depth:** [StateFlow, SharedFlow and channels](https://github.com/zcecc22/kotlin-manual/blob/main/docs/14-stateflow-sharedflow-channels.md).

---

## Rules of thumb

- A `suspend` function is safe on the main thread. If it blocks, it switches to `Dispatchers.IO` itself.
- Launch in a scope that Android gives you. Never in `GlobalScope`.
- `coroutineScope` with `async` for parallel work.
- Catch specific exceptions, and never swallow a `CancellationException`.
- `suspend` for one result, `Flow` for many, `StateFlow` for a current value.
- `update { }` with immutable data.
