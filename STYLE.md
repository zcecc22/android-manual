# Android Style Guide

Rules, not preferences. Each one is decidable: given a piece of code, you can say whether it follows the rule.

The ordering is by how often it comes up in review. If you only internalise the first four sections you will write code that looks like it belongs. For the language itself, the [Kotlin style guide](https://github.com/zcecc22/kotlin-manual/blob/main/STYLE.md) applies.

---

## 1. Composables

**A composable that shows something is a noun in `UpperCamelCase` and returns nothing.** One that returns a value starts in lower case: `rememberDraft()`.

**It either shows something or returns something,** never both.

**Order of parameters:** required ones, `modifier`, optional ones, then a trailing content lambda.

**Every reusable composable has `modifier: Modifier = Modifier`,** and applies it to its outermost element, first in the chain, exactly once.

```kotlin
// Good
@Composable
fun NoteCard(note: Note, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Text(note.title, Modifier.padding(16.dp), fontWeight = if (selected) FontWeight.Bold else null)
    }
}

// Bad — no modifier, and the card decides on its margin
@Composable
fun BadNoteCard(note: Note, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.padding(16.dp)) { Text(note.title) }
}
```

**No outer margin in a component.** Spacing is the business of whoever places it.

**Callbacks are named `onX`,** in the present tense: `onClick`, `onDelete`, not `onDeleted` or `deleteNote`.

**Lambdas pass values up, not objects from the UI:** `onQueryChange: (String) -> Unit`.

**Each screen has two composables:** `NotesRoute` gets the view model, `NotesScreen` gets the state and lambdas. Only the second one has previews and tests.

**No more than one element at the top level** of a composable, unless it's an extension of a scope such as `ColumnScope`.

---

## 2. State

**State is hoisted to the lowest place that needs it,** and no higher (chapter 09).

**No `MutableState` as a parameter.** Value down, lambda up.

```kotlin
// Good
@Composable
fun DoneBox(done: Boolean, onDoneChange: (Boolean) -> Unit) = Checkbox(done, onDoneChange)

// Bad
@Composable
fun BadDoneBox(done: MutableState<Boolean>) = Checkbox(done.value, { done.value = it })
```

**`rememberSaveable` for what the user has entered or chosen,** `remember` for the rest.

**No mutable collection in a `mutableStateOf`.** Use an immutable list, or `mutableStateListOf`.

**What can be computed isn't stored.** `derivedStateOf` only if the input changes more often than the result.

**No side effects in the body of a composable.** They belong in event handlers and effects.

**The keys of an effect are everything it uses** that should restart it. Anything else goes through `rememberUpdatedState`. `LaunchedEffect(Unit)` needs a reason (chapter 16).

---

## 3. View models

**One `StateFlow` per screen,** of an immutable type. Loading, content and error are a sealed type (chapter 12).

**Functions are named after what happened,** not after what they do: `onQueryChange`, `onRetry`. They return nothing.

**No `Context`, no `View`, no resources, no `NavBackStack` in a view model.** Text for the user is a resource ID or a type, which the UI translates.

**`collectAsStateWithLifecycle()`,** never `collectAsState()`.

**`stateIn` with `WhileSubscribed(5_000)`** for state derived from flows.

**Events for the UI are part of the state,** and the UI reports when it has handled them.

---

## 4. Threads and scopes

**The main thread only for UI.** No file, no database, no network, no large JSON.

**Suspend functions are main-safe.** The function that blocks switches the dispatcher, not its caller (chapter 15).

**Work belongs to a scope that fits its life:** `viewModelScope`, `lifecycleScope`, the application's scope, or WorkManager. No `GlobalScope`, and no `CoroutineScope()` that nobody cancels. The exception is a receiver between `goAsync()` and `finish()`.

**Dispatchers are injected** where a test has to control them.

**Never swallow `CancellationException`.**

---

## 5. Data and architecture

**The UI knows view models, view models know repositories, repositories know Room, DataStore and HTTP.** Nobody knows anyone above.

**One source of truth for each piece of data.** For anything from the network, it's the database.

**Separate types for the network, the database and the UI,** as soon as they differ. No `@Serializable` DTO in a composable.

**Reading returns a `Flow`, writing is a `suspend` function.**

**Dependencies come through the constructor.** Only the container and a factory may know the `Application`.

**Every schema change has a migration and a test for it.** No `fallbackToDestructiveMigration` with data that belongs to the user.

---

## 6. Resources and theme

**No text for the user in the code.** `stringResource`, with placeholders, never joined from pieces. `pluralStringResource` for quantities.

**No colours or text sizes in a composable.** `MaterialTheme.colorScheme` and `MaterialTheme.typography`.

```kotlin
// Good
@Composable
fun Hint(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

// Bad
@Composable
fun BadHint(text: String) = Text(text, color = Color.Gray, fontSize = 12.sp)
```

**`dp` for sizes, `sp` for text.** No fixed height on anything that contains text.

**`start` and `end`,** not left and right.

**Resource names are lower case with underscores:** `ic_note`, `note_count`. Strings are named for their meaning, not for their wording.

---

## 7. Accessibility

**Every icon that can be clicked has a `contentDescription`** from the resources. Decoration has `null`, explicitly.

**Touch targets are at least 48 dp.**

**Colour is never the only sign** of a state.

**Every gesture has another way** (chapter 26).

---

## 8. Layout

**Decide by the window's size,** never by "is it a tablet" or by orientation (chapter 33).

**Insets come from `Scaffold` or a padding modifier,** never as a constant.

**`key` in every lazy list whose items can move.**

**Values that change at each frame are read in a lambda modifier:** `offset { }`, `graphicsLayer { }`.

---

## 9. System and security

**`android:exported="false"`,** unless someone else must call it. If they must, all input is untrusted.

**`PendingIntent` with `FLAG_IMMUTABLE` and an explicit target.**

**A permission is requested at the moment it's needed,** and the app works without it.

**No secrets in the APK.** Everything in there can be read.

**No personal data in the log.** No debug logs in the release.

**HTTPS only.**

---

## 10. Build

**All versions in `libs.versions.toml`.** No version in a build file, and no `+`.

**`warningsAsErrors` for lint,** with a baseline for old findings. `@Suppress` at the narrowest scope, with a reason.

**R8 is on in the release build,** from the first day (chapter 38).

**Every keep rule has a comment** that says who needs the name.

**Keys and passwords are outside the repository.**

**`@OptIn` at the function that needs it,** not for the whole module.

---

## 11. Files and packages

**Packages by feature:** `notes.editor`, `notes.search`. What everyone needs is in `data` and `ui.theme`.

**A screen's file is named after it,** `EditorScreen.kt`, and contains the route, the screen and its private parts. The view model has its own.

**Previews are `private`,** at the end of the file.

---

## 12. Tests

**View models and repositories are tested without a device,** with fakes instead of mocks (chapter 22).

**UI tests find elements by what the user sees:** text, content description, role. `testTag` only if there's nothing of the kind.

**No `Thread.sleep`.** Virtual time, or `waitUntil`.

**A state restoration test for every screen with input.**

---

## 13. Review checklist

- [ ] `modifier` parameter present, applied first and once
- [ ] No `MutableState` or view model passed down
- [ ] Input survives rotation and process death
- [ ] No side effect in a composable's body, effects have the right keys
- [ ] `collectAsStateWithLifecycle`, one state per screen
- [ ] Nothing blocks the main thread
- [ ] Texts in resources, colours and styles from the theme
- [ ] Content descriptions, 48 dp, tried with 200 % text
- [ ] Tried in a narrow and a wide window, in dark mode
- [ ] Nothing exported by mistake, pending intents immutable
- [ ] Permission refused: does the app still work?
- [ ] Migration written and tested
- [ ] Release build tried

---

## Sources

This guide condenses the official recommendations, reordered by frequency, and adds rules where they leave a choice open:

- [API guidelines for Compose](https://github.com/androidx/androidx/blob/androidx-main/compose/docs/compose-api-guidelines.md)
- [Recommendations for Android architecture](https://developer.android.com/topic/architecture/recommendations)
- [Android's Kotlin style guide](https://developer.android.com/kotlin/style-guide)
- [Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

Where this manual's chapters found a specific trap, the rule here follows the chapter.
