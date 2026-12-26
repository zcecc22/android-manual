# The Android Manual

A working reference for building Android apps with Kotlin and Compose, written for people who already program well in something else.

**Targets Android 17**: compileSdk 37.2, targetSdk 37, minSdk 31, with Kotlin 2.5.0, Android Gradle Plugin 9.5.3, Gradle 9.9.4 and the Compose BOM 2026.12.00. Anything that needs a newer system than Android 12, or a recent tool, is marked inline in the source, e.g. `<!-- API 37+ -->` or `<!-- AGP 9.3+ -->`.

**Compose and Jetpack only.** That means the platform SDK, Google's AndroidX libraries and kotlinx. No Hilt, Retrofit, OkHttp or Coil: dependency injection and HTTP are done by hand, in a few dozen lines. Bigger projects use those libraries, and the manual says where. Knowing the shape of the thing is what makes them readable later. Views and XML layouts appear only where you have to deal with them (chapter 36).

**Only the current way.** Navigation 3, Room 3, built-in Kotlin, edge-to-edge. What they replaced gets a line, so that you recognise it in older code.

| | |
|---|---|
| Kotlin, coroutines, serialization | 2.5.0, 1.11.0, 1.13.0 |
| Material 3, Material adaptive | 1.5.0, 1.3.0 |
| Navigation 3, Lifecycle, Activity, Core | 1.2.2, 2.11.1, 1.13.1, 1.20.0 |
| Room 3, KSP, DataStore, WorkManager | 3.0.3, 2.3.16, 1.3.0, 2.12.0 |
| Biometric, Robolectric | 1.4.0, 4.18.1 |

---

## Who this is for

You already program well, on the web, on servers or elsewhere. You do not need to be told what a loop is. What you need is:

- the places where Android works differently from what you know, above all that the system may end your app at any time,
- the current tools among fifteen years of outdated advice,
- the specific traps that bite everyone in their first months.

---

## Two ways in

**New to Kotlin, or it's been a while?** Start with Tier 0. Its four chapters cover the Kotlin that the rest of the manual uses. Each opens with what's new in recent versions, for those who come back to it.

**Current in Kotlin?** Start with chapter 05.

You don't need another book for either. If you want more depth, Tier 0 links to the matching chapters of [The Kotlin Manual](https://github.com/zcecc22/kotlin-manual).

---

## Reading order

Chapters are grouped in **tiers by priority**, not by difficulty. Read Tier 1 in order, because it builds. After that the tiers are largely independent, so take them when you need them.

The tier list below is the authority on reading order. File numbers are just stable identifiers.

### Tier 0 — Kotlin essentials

Skip it if you know current Kotlin.

| # | Chapter | Covers |
|---|---|---|
| 01 | [Values, null safety and control flow](docs/01-values-null-safety-control-flow.md) | `val`, `T?`, `?.` and `?:`, `when`, loops, exceptions |
| 02 | [Functions, lambdas and extensions](docs/02-functions-lambdas-extensions.md) | Default arguments, trailing lambdas, receivers, `apply` and `let` |
| 03 | [Classes, data and sealed types, collections](docs/03-classes-and-collections.md) | Data, sealed and enum types, `copy`, `by`, list operations |
| 04 | [Coroutines and Flow](docs/04-coroutines-and-flow.md) | `suspend`, scopes, dispatchers, cancellation, `Flow`, `StateFlow` |

### Tier 1 — Core

Everything else assumes these. Read all ten, in order.

| # | Chapter | Covers |
|---|---|---|
| 05 | [Orientation](docs/05-orientation.md) | What an app is made of, the smallest app, tools, versions, reading older code |
| 06 | [Project, Gradle and manifest](docs/06-project-gradle-manifest.md) | Version catalog, build files, variants, the merged manifest, modules |
| 07 | [Activities, processes and lifecycle](docs/07-activities-processes-lifecycle.md) | Rotation, process death, what survives which, `Context`, tasks |
| 08 | [Compose basics](docs/08-compose-basics.md) | Composables, state down and events up, slots, previews |
| 09 | [State and recomposition](docs/09-state-and-recomposition.md) | `remember`, hoisting, what runs again, identity, phases |
| 10 | [Layout and modifiers](docs/10-layout-and-modifiers.md) | `Row`, `Column`, `Box`, modifier order, constraints |
| 11 | [Lists, text and input](docs/11-lists-text-input.md) | Lazy lists and keys, text fields, validation, keyboard and focus |
| 12 | [ViewModel and UI state](docs/12-viewmodel-ui-state.md) | One state per screen, `StateFlow`, events, `SavedStateHandle` |
| 13 | [Navigation](docs/13-navigation.md) | Navigation 3: a back stack you own, arguments, results, tabs |
| 14 | [Resources and configuration changes](docs/14-resources-and-configuration.md) | Strings, plurals, images, dark mode, configuration changes |

### Tier 2 — Data and async

| # | Chapter | Covers |
|---|---|---|
| 15 | [Coroutines on Android](docs/15-coroutines-on-android.md) | The main thread, scopes, main-safety, callbacks to coroutines, errors |
| 16 | [Side effects in Compose](docs/16-side-effects-in-compose.md) | `LaunchedEffect`, `DisposableEffect`, following the lifecycle |
| 17 | [Room](docs/17-room.md) | Entities, DAOs, observable queries, relations, migrations |
| 18 | [DataStore and files](docs/18-datastore-and-files.md) | Settings, typed storage, files, backup rules |
| 19 | [Networking](docs/19-networking.md) | `HttpURLConnection` with coroutines, failures, offline first, images |
| 20 | [Architecture and dependency injection by hand](docs/20-architecture-and-di.md) | Layers, repositories, a container by hand, when a framework pays off |

### Tier 3 — Engineering

| # | Chapter | Covers |
|---|---|---|
| 21 | [Material theming](docs/21-material-theming.md) | Colour roles, typography, shapes, your own values, dark mode setting |
| 22 | [Testing](docs/22-testing.md) | View models, Compose UI, Room and HTTP on your computer, and what needs a device |
| 23 | [Debugging and tooling](docs/23-debugging-and-tooling.md) | Logcat, crashes, exit reasons, `adb`, StrictMode, lint, leaks |
| 24 | [Permissions](docs/24-permissions.md) | Avoiding them, asking, handling a no, special access |
| 25 | [Intents and deep links](docs/25-intents-and-deep-links.md) | Opening other apps, results, App Links, protecting entry points |
| 26 | [Accessibility](docs/26-accessibility.md) | Semantics, names, states, touch targets, contrast, keyboard |

### Tier 4 — Platform for real work

Take these as your app demands them. The exception is 33, which concerns every app.

| # | Chapter | Covers |
|---|---|---|
| 27 | [WorkManager](docs/27-workmanager.md) | Work that must be finished: constraints, retries, periodic work, Doze |
| 28 | [Services and foreground work](docs/28-services-and-foreground-work.md) | Types, start restrictions, time limits, playback, stopping |
| 29 | [Notifications](docs/29-notifications.md) | Channels, pending intents, actions, progress, live updates |
| 30 | [Broadcasts and alarms](docs/30-broadcasts-and-alarms.md) | Receivers, `goAsync`, exact and inexact alarms, restarts, time zones |
| 31 | [Sharing, photo picker and FileProvider](docs/31-sharing-pickers-fileprovider.md) | The share sheet, content URIs, photos, camera, documents, clipboard |
| 32 | [Keystore and biometrics](docs/32-keystore-and-biometrics.md) | Encrypting with hardware keys, biometric prompts, what they're worth |
| 33 | [Adaptive layouts and edge-to-edge](docs/33-adaptive-layouts-edge-to-edge.md) | Window size classes, list and detail, insets, the keyboard |

### Tier 5 — Advanced and occasional

Read 38 before your first release.

| # | Chapter | Covers |
|---|---|---|
| 34 | [Animation and gestures](docs/34-animation-and-gestures.md) | Values, springs, visibility, shared elements, dragging and zooming |
| 35 | [Custom drawing and layout](docs/35-custom-drawing-and-layout.md) | `Canvas`, drawing modifiers, `Layout`, `Modifier.Node` |
| 36 | [Views interop](docs/36-views-interop.md) | `AndroidView`, `WebView`, `ComposeView`, migrating step by step |
| 37 | [Performance](docs/37-performance.md) | Measuring, baseline profiles, start-up, recomposition, memory |
| 38 | [R8, signing and release](docs/38-r8-signing-release.md) | Shrinking, keep rules, stack traces, keys, checklist, the store |

### Reference

- **[STYLE.md](STYLE.md)** — the style guide, as decidable rules with examples. Read it after Tier 1; reread it after Tier 3.
- **[CHEATSHEET.md](CHEATSHEET.md)** — one page of code and commands, for when you know what you want and forget how to spell it.

---

## Conventions used throughout

Callouts are consistent, so you can skim for them.

> **Coming from web/React:** Where Android or Compose will surprise you because of habits from the browser.

> **Coming from backend work:** Where it will surprise you because of habits from servers.

> ⚠️ **Gotcha:** A trap that bites real people in real code. These are the highest-value paragraphs in the manual.

> **In older code** you'll see what a current API has replaced.

Every chapter opens with one line on what you'll be able to do afterwards, and closes with **Rules of thumb**, short statements you can actually apply while writing code.

Results are shown as `// =>` comments, and printed output as `// prints:`. Code that intentionally fails is labelled **`// Does not compile`** or **`// Throws`**. The examples belong to a notes app, `com.example.notes`. Imports are left out where Android Studio adds the right one by itself.

### What was checked, and how

- **Compiled:** the Kotlin examples, against the versions above, apart from fragments and lines marked as failing. The app was also run through Android's lint and built as a signed release with R8.
- **Run:** the results shown, on the JVM or on Robolectric's Android 17. So were many of the behaviours described in the text, such as what recomposes, what survives a restored state, what a worker returns, and how two panes behave.
- **Not run:** nothing was tried on a device or an emulator. What the manual says about process death by the system, permission and biometric dialogs, notifications on the screen, Doze, the Keystore hardware, frame times and the store comes from the official documentation. So do most `adb` commands.

### Checking the examples

`tools/check.sh` compiles the examples as an Android project, runs them under Robolectric, compares the results with the comments, repeats the behaviour tests in `tools/behaviours`, and builds a release with R8. It runs on Linux and needs Python 3, curl and an Android SDK with platform 37.2 and build tools 37.0.0. The same script runs on every push. Lint, signing and the build file snippets were checked by hand, and aren't part of it.

---

## The five-minute version

If you read nothing else, these are the differences that cause the most early pain:

1. **The system owns your process.** It ends it in the background without asking, and later acts as if nothing had happened. Whatever must survive is in saved state or on disk. → [Ch. 07](docs/07-activities-processes-lifecycle.md)
2. **The UI is a function of state.** You don't change what's on the screen. You change state, and Compose calls your functions again, at any time and as often as it likes. → [Ch. 08](docs/08-compose-basics.md), [Ch. 09](docs/09-state-and-recomposition.md)
3. **The order of modifiers matters.** They wrap each other from the outside in, so padding before a background isn't padding after it. → [Ch. 10](docs/10-layout-and-modifiers.md)
4. **One immutable state per screen, in a view model.** The screen shows it and sends events back. That one pattern makes rotation, testing and previews easy. → [Ch. 12](docs/12-viewmodel-ui-state.md)
5. **Every piece of work has an owner.** A screen's work ends with the screen, and what must be finished goes to WorkManager. → [Ch. 15](docs/15-coroutines-on-android.md), [Ch. 27](docs/27-workmanager.md)
