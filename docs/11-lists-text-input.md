# 11 — Lists, text and input

*After this chapter you can show ten thousand rows without stutter, and build a form that validates as you type and treats the keyboard properly.*

---

## Lazy lists

A `Column` composes all of its children. A `LazyColumn` composes only those on the screen:

```kotlin
@Composable
fun NoteList(notes: List<Note>, onOpen: (Long) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") { Text("${notes.size} notes") }

        items(notes, key = { it.id }, contentType = { "note" }) { note ->
            ListItem(
                onClick = { onOpen(note.id) },
                modifier = Modifier.animateItem(),
                supportingContent = { Text(note.body, maxLines = 1) },
            ) {
                Text(note.title)
            }
        }
    }
}
```

The braces hold a description, not composables. `item` and `items` are functions of the list's scope, and each takes a composable lambda.

- **`key`** ties state and scroll position to the note instead of the position. Always give one. It must be unique in the list, or it crashes, and it has to be something that fits into saved state: a number or a string.
- **`contentType`** lets the list reuse rows of the same kind. Useful when there are several.
- **`animateItem()`** animates insertion, removal and moving. It needs the keys.
- **`contentPadding`** is padding that scrolls along. `Modifier.padding` would cut off the content at the edge.

`LazyRow`, `LazyVerticalGrid` and `HorizontalPager` work alike. `stickyHeader { }` keeps a heading at the top.

> ⚠️ **Gotcha:** State in a row that has scrolled out of view is gone, if it's in `remember`. `rememberSaveable` survives in a lazy list as long as the item has a key.

### Scrolling

```kotlin
@Composable
fun ListWithButton(notes: List<Note>) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    Box {
        LazyColumn(state = listState) {
            items(notes, key = { it.id }) { Text(it.title) }
        }
        if (scrolled) {
            Button(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) { Text("Top") }
        }
    }
}
```

`rememberLazyListState` saves the position across rotation and process death by itself.

For lists that are too long to load at once there's Jetpack's Paging library. A few thousand small rows from Room don't need it.

### Swiping and refreshing

`SwipeToDismissBox` and `PullToRefreshBox` are ready-made:

```kotlin
@Composable
fun RefreshableNotes(notes: List<Note>, refreshing: Boolean, onRefresh: () -> Unit) {
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh) {
        LazyColumn(Modifier.fillMaxSize()) {
            items(notes, key = { it.id }) { ListItem { Text(it.title) } }
        }
    }
}
```

A gesture isn't discoverable and not everybody can perform it. Offer the same action in a menu.

---

## Text

```kotlin
@Composable
fun Texts() {
    Text("Title", style = MaterialTheme.typography.headlineSmall)
    Text("One line only", maxLines = 1, overflow = TextOverflow.Ellipsis)
    SelectionContainer { Text("This can be selected and copied") }
    Text(
        buildAnnotatedString {
            append("Read the ")
            withLink(LinkAnnotation.Url("https://example.com/terms")) { append("terms") }
            append(" and ")
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("agree") }
        },
    )
}
```

Take sizes from the theme (chapter 21), not from `fontSize = 17.sp`.

---

## Text fields

A text field's state is a `TextFieldState`: the text, the selection and the undo history.

```kotlin
@Composable
fun TitleField(state: TextFieldState, error: String?) {
    OutlinedTextField(
        state = state,
        label = { Text("Title") },
        isError = error != null,
        supportingText = { if (error != null) Text(error) },
        lineLimits = TextFieldLineLimits.SingleLine,
        inputTransformation = InputTransformation.maxLengthTrim(80),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun Editor(onSave: (String) -> Unit) {
    val title = rememberTextFieldState()
    val blank by remember { derivedStateOf { title.text.isBlank() } }

    Column(Modifier.imePadding()) {
        TitleField(title, error = if (blank) "Enter a title" else null)
        Button(onClick = { onSave(title.text.toString()) }, enabled = !blank) { Text("Save") }
    }
}
```

- `rememberTextFieldState` is saveable. A half-typed text survives.
- Change it from code with `state.setTextAndPlaceCursorAtEnd("...")` or `state.clearText()`.
- `inputTransformation` filters what's typed. `outputTransformation` changes what's shown, such as spaces in a card number, without touching the text.
- For passwords there's `SecureTextField`.

> **In older code** you'll find `TextField(value = text, onValueChange = { text = it })`. It still works. But the value makes a round trip through your state at every keystroke, and if anything on that path is asynchronous, such as a `StateFlow`, characters get lost or the cursor jumps. Don't use it for new code.

### Reacting while typing

`snapshotFlow` turns state into a flow, and then you have all of its operators:

```kotlin
@OptIn(FlowPreview::class)
@Composable
fun SearchField(onSearch: suspend (String) -> Unit) {
    val query = rememberTextFieldState()

    LaunchedEffect(query) {
        snapshotFlow { query.text.toString() }
            .debounce(300.milliseconds)
            .distinctUntilChanged()
            .collectLatest { onSearch(it) }
    }

    OutlinedTextField(query, label = { Text("Search") }, lineLimits = TextFieldLineLimits.SingleLine)
}
```

`debounce` waits for a pause, and `collectLatest` cancels a running search when the next one starts. `LaunchedEffect` is explained in chapter 16.

### Validation

- Show an error once the user has left the field or tried to save, not at the first character.
- Don't disable the button without saying what's missing.
- Validate in the view model, and again on the server.

---

## Keyboard and focus

```kotlin
@Composable
fun Login(onLogin: (String, String) -> Unit) {
    val user = rememberTextFieldState()
    val password = rememberTextFieldState()
    val first = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun submit() {
        keyboard?.hide()
        onLogin(user.text.toString(), password.text.toString())
    }

    Column {
        OutlinedTextField(
            state = user,
            label = { Text("Email") },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier
                .focusRequester(first)
                .semantics { contentType = ContentType.Username },
        )
        OutlinedSecureTextField(
            state = password,
            label = { Text("Password") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            onKeyboardAction = { submit() },
            modifier = Modifier.semantics { contentType = ContentType.Password },
        )
        Button(onClick = { submit() }) { Text("Log in") }
    }

    LaunchedEffect(Unit) { first.requestFocus() }
}
```

- `imeAction` sets the key at the bottom right: *Next* moves on by itself, *Go* and *Send* call `onKeyboardAction`.
- `contentType` in the semantics tells password managers what the field is for. Leave it out, and nobody can log in comfortably.

> ⚠️ **Gotcha:** `requestFocus()` in the body of a composable has no effect, since the field hasn't been attached yet. Call it from an effect or an event.

> ⚠️ **Gotcha:** From Android 17, the keyboard isn't restored by itself after a rotation. If the field should keep it, request the focus again, or set `android:windowSoftInputMode` to `stateAlwaysVisible`. <!-- API 37+ -->

---

## Rules of thumb

- `LazyColumn` for anything that can grow, always with a `key`.
- `contentPadding`, not `padding`, around a scrolling list.
- `TextFieldState` for text input, never a string that goes through a flow.
- Set `keyboardType`, `imeAction` and `contentType` on every field.
- Debounce searches and cancel the old ones.
- Every swipe has an equivalent in a menu.
