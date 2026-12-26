# 10 — Layout and modifiers

*After this chapter you can arrange elements the way you want on the first or second try, and explain what a chain of modifiers does by reading it in order.*

---

## Three layouts

Nearly everything is built from three:

```kotlin
@Composable
fun Layouts() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {     // top to bottom
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {  // side by side
            Text("Left")
            Text("Right")
        }
        Box(Modifier.size(80.dp)) {                                // on top of each other
            Text("back", Modifier.align(Alignment.TopStart))
            Text("front", Modifier.align(Alignment.BottomEnd))
        }
    }
}
```

Two parameters place the children:

- **Arrangement** is along the main axis: vertical in a `Column`, horizontal in a `Row`. `spacedBy`, `SpaceBetween`, `Center`.
- **Alignment** is across it: `Column(horizontalAlignment = Alignment.CenterHorizontally)`.

> **Coming from web/React:** `Row` and `Column` are flexbox with a fixed direction. Arrangement is `justify-content` and `gap`, alignment is `align-items`, and `weight` is `flex-grow`. There are no margins: space around something is padding, or the parent's arrangement.

`FlowRow` wraps to the next line when it's full. For chips and tags:

```kotlin
@Composable
fun Tags(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (tag in tags) SuggestionChip(onClick = {}, label = { Text(tag) })
    }
}
```

---

## Units

- **`dp`**, density-independent pixels, for sizes. About 160 to the inch on every screen.
- **`sp`** for text. The same, but scaled by the font size that the user has chosen.

Never give a height in `dp` to something that contains text. At twice the font size, it gets cut off. Use `heightIn(min = 48.dp)`.

---

## Modifiers

A modifier decorates an element: size, padding, background, clicks, semantics. **Order matters, and it goes from the outside in**:

```kotlin
@Composable
fun Order() {
    Column {
        Text("A", Modifier.background(Color.Yellow).padding(16.dp))   // yellow includes the padding
        Text("B", Modifier.padding(16.dp).background(Color.Yellow))   // yellow only behind the text
        Text("C", Modifier.clickable { }.padding(16.dp))              // the padding is clickable too
        Text("D", Modifier.padding(16.dp).clickable { })              // only the text is
    }
}
```

Read it as a set of wrappers. `padding(16.dp).background(Yellow)` says "leave 16 dp free, and paint inside that". So for a round card with a click effect: `clip`, then `background`, then `clickable`, then `padding`.

The common ones:

| | |
|---|---|
| Size | `size(48.dp)`, `width`, `fillMaxWidth()`, `heightIn(min = 48.dp)`, `aspectRatio(16f / 9)` |
| Space | `padding(horizontal = 16.dp, vertical = 8.dp)` |
| Looks | `background`, `border`, `clip(RoundedCornerShape(12.dp))`, `alpha`, `shadow` |
| Input | `clickable`, `combinedClickable`, `toggleable`, `selectable` |
| Scrolling | `verticalScroll(rememberScrollState())` |
| Only in `Row`/`Column` | `weight(1f)`, `align` |
| Only in `Box` | `align`, `matchParentSize()` |

To apply one conditionally, use `then`:

```kotlin
fun Modifier.selectedBorder(selected: Boolean, color: Color): Modifier =
    then(if (selected) Modifier.border(2.dp, color, RoundedCornerShape(8.dp)) else Modifier)
```

---

## How layout works

Understanding this one paragraph saves hours. The parent hands each child **constraints**: a minimum and a maximum width and height. The child picks a size within them and reports it back. The parent then places the child. Each child is measured **once**.

So a child can't be larger than its parent allows, even if you write `size(500.dp)`. `size` means "as close to this as the constraints permit". `requiredSize` ignores the constraints, and is almost always a mistake.

`weight` divides what is left after the other children have been measured:

```kotlin
@Composable
fun TitleRow(title: String, date: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(date)                      // measured first, always gets its full width
    }
}
```

> ⚠️ **Gotcha:** Without the `weight`, a long title takes the whole row, and the date is squeezed to nothing. That's the most frequent layout bug, and you only see it with long texts, large fonts or another language.

> ⚠️ **Gotcha:** A `LazyColumn` within a `Column(Modifier.verticalScroll(...))` crashes with "Vertically scrollable component was measured with an infinity maximum height constraints". A scrolling container offers its children infinite height, and a lazy list would have to create all its items. Put everything into *one* `LazyColumn`, with `item { }` for the parts above and below.

---

## Constraints as input

`BoxWithConstraints` tells you how much room there is and lets you decide by it:

```kotlin
@Composable
fun Adaptive(content: @Composable () -> Unit, side: @Composable () -> Unit) {
    BoxWithConstraints {
        if (maxWidth < 600.dp) {
            Column { content(); side() }
        } else {
            Row { Box(Modifier.weight(2f)) { content() }; Box(Modifier.weight(1f)) { side() } }
        }
    }
}
```

It composes its content during layout, which costs something. Use it for components. For whole screens there are window size classes (chapter 33).

When children need to know each other's size, `Modifier.height(IntrinsicSize.Min)` on the parent asks them first how small they can get. That's how you make a divider as tall as the text next to it:

```kotlin
@Composable
fun TwoTexts(a: String, b: String) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        Text(a, Modifier.weight(1f))
        VerticalDivider()
        Text(b, Modifier.weight(1f))
    }
}
```

For anything beyond that, write your own layout (chapter 35). It's easier than it sounds.

---

## Edge to edge

Your app draws under the status bar and the navigation bar. Since Android 15 that's the default, and since Android 16 there's no way out of it for apps that target it. <!-- API 36+ --> The areas you should keep clear are called **insets**:

```kotlin
@Composable
fun FullScreenImage(image: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        image()                                                        // behind the bars, fine
        Text("Caption", Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(16.dp))
    }
}
```

- `Scaffold`, `TopAppBar` and `NavigationBar` do this on their own.
- `safeDrawingPadding()` avoids the bars, the display cutout and the keyboard.
- `imePadding()` avoids only the keyboard. For a text field at the bottom of the screen.

An inset is *consumed* once applied: a nested `safeDrawingPadding()` adds nothing on top.

Chapter 33 covers the rest.

---

## Debugging a layout

- Give the suspect a `Modifier.border(1.dp, Color.Red)`.
- Android Studio's *Layout Inspector* shows the tree, the sizes and the number of recompositions for a running app.
- Test with a long text, a font scale of 2, and a right-to-left language. `start` and `end` mirror themselves, `left` and `right` don't exist here for a reason.

---

## Rules of thumb

- Read modifiers from the outside in.
- `weight(1f)` on the element that may give way.
- `spacedBy` in the parent instead of padding on each child.
- Minimum heights, not fixed ones, for anything with text.
- One scrolling container per direction.
- When a size is ignored, look at the parent's constraints.
