# 34 — Animation and gestures

*After this chapter you can animate changes of state, let elements appear and move between screens, and respond to dragging in a way that feels right.*

---

## Animating a value

In Compose you don't animate elements, but values. The simplest case: a value that should *slide* to its new target instead of jumping there.

```kotlin
@Composable
fun FavouriteStar(on: Boolean) {
    val scale by animateFloatAsState(if (on) 1.3f else 1f, label = "scale")
    val tint by animateColorAsState(if (on) Color(0xFFFFB300) else Color.Gray, label = "tint")
    Icon(
        painterResource(R.drawable.add),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
    )
}
```

`animateDpAsState`, `animateOffsetAsState` and others work alike. If the target changes on the way, the motion turns round smoothly, keeping its speed. You need no code for that.

---

## Which function?

| I want | Use |
|---|---|
| a value to follow its target | `animate*AsState` |
| something to appear and disappear | `AnimatedVisibility` |
| to replace one content by another | `AnimatedContent`, `Crossfade` |
| a size to change smoothly | `Modifier.animateContentSize()` |
| items of a list to move | `Modifier.animateItem()` (chapter 11) |
| several values together | `updateTransition` |
| endless repetition | `rememberInfiniteTransition` |
| to control it from a coroutine | `Animatable` |

```kotlin
@Composable
fun ErrorBanner(message: String?) {
    AnimatedVisibility(visible = message != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Text(message.orEmpty(), Modifier.fillMaxWidth().padding(16.dp))
    }
}

@Composable
fun AnimatedCounter(count: Int) {
    AnimatedContent(
        targetState = count,
        transitionSpec = {
            if (targetState > initialState) slideInVertically { it } togetherWith slideOutVertically { -it }
            else slideInVertically { -it } togetherWith slideOutVertically { it }
        },
        label = "count",
    ) { value -> Text("$value") }
}
```

> ⚠️ **Gotcha:** In `AnimatedContent`, use the parameter, `value`, and not `count` from outside. During the transition both contents are visible, and otherwise both show the new number.

> ⚠️ **Gotcha:** In `ErrorBanner`, the text is gone during the exit animation, because `message` is already `null`. Remember the last non-null value, if that bothers you.

---

## Springs and tweens

How a value gets to its target is a **spec**. The default is a *spring*. It has no fixed duration, but stiffness and damping, and can take over any speed. That's why it feels natural for things that people touch.

```kotlin
val bouncy: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
val timed: AnimationSpec<Float> = tween(durationMillis = 300, easing = FastOutSlowInEasing)
```

In a Material app, take them from the theme, and your motion will match that of the components:

```kotlin
@Composable
fun Expandable(open: Boolean) {
    val height by animateDpAsState(
        targetValue = if (open) 200.dp else 56.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "height",
    )
    Box(Modifier.fillMaxWidth().height(height))
}
```

*Spatial* specs, for position and size, may overshoot. *Effects* specs, for colour and transparency, don't.

---

## `Animatable`

If you need control, for sequences or to interrupt something:

```kotlin
@Composable
fun ShakeOnError(errors: Int, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    LaunchedEffect(errors) {
        if (errors > 0) {
            for (x in listOf(-12f, 12f, -8f, 8f, 0f)) offset.animateTo(x, tween(50))
        }
    }
    Box(Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }) { content() }
}
```

`animateTo` suspends until it's done. `snapTo` jumps. A new `animateTo` cancels the one before.

---

## Performance

An animation changes something at every frame. Read the value as *late* as possible (chapter 09):

- `Modifier.graphicsLayer { alpha = a; translationX = x }` changes neither composition nor layout. This is the best option for transparency, scale, rotation and position.
- `Modifier.offset { }` costs layout.
- `Modifier.size(animated)` costs layout for everything around it, too. Fine for one panel, not for fifty rows.

---

## Shared elements

An image that grows from the list into the detail view is a *shared element*. Both places name the same key:

```kotlin
@Composable
fun PhotoZoom() {
    var open by rememberSaveable { mutableStateOf(false) }
    SharedTransitionLayout {
        AnimatedContent(open, label = "zoom") { isOpen ->
            Box(
                Modifier
                    .sharedElement(rememberSharedContentState("photo"), this@AnimatedContent)
                    .size(if (isOpen) 300.dp else 80.dp)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable { open = !open },
            )
        }
    }
}
```

Between screens, wrap the `NavDisplay` in a `SharedTransitionLayout` and use `LocalNavAnimatedContentScope.current` as the scope.

---

## Gestures

Take the highest level that does the job:

1. **Components**: `clickable`, `combinedClickable` for long presses, `verticalScroll`, `SwipeToDismissBox`. They include accessibility, keyboard and visual feedback.
2. **Gesture modifiers**: `draggable`, `anchoredDraggable`, `transformable`.
3. **`pointerInput`**, when nothing else fits.

```kotlin
@Composable
fun ZoomableImage(painter: androidx.compose.ui.graphics.painter.Painter) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { _, zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset += pan
    }
    Image(
        painter,
        contentDescription = null,
        modifier = Modifier
            .transformable(state)
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y
            },
    )
}
```

```kotlin
@Composable
fun DragBox() {
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    Box(
        Modifier
            .offset { IntOffset(x.value.roundToInt(), 0) }
            .size(80.dp)
            .background(Color.Blue)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, amount ->
                        change.consume()
                        scope.launch { x.snapTo(x.value + amount.x) }
                    },
                    onDragEnd = { scope.launch { x.animateTo(0f) } },      // springs back
                )
            },
    )
}
```

- `pointerInput(key)` restarts when the key changes. If its lambda uses changing values, use `rememberUpdatedState` (chapter 16).
- `change.consume()` tells other elements, such as a scrolling parent, that this movement has been used.

---

## Restraint

Animation explains: where did this come from, what has changed? If it explains nothing, it's a delay. About 200 to 400 ms is right for most things. Respect the user's setting for less motion. Compose does so in its own animations, by finishing them at once.

---

## Rules of thumb

- Animate values, let the UI follow.
- Springs for what moves, tweens for what fades.
- `graphicsLayer { }` for anything that runs at every frame.
- Use the lambda's parameter in `AnimatedContent`.
- High-level gestures first, `pointerInput` last.
- Every gesture has another way (chapter 26).
