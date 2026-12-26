# 35 — Custom drawing and layout

*After this chapter you can draw a chart, write a layout that Compose doesn't have, and package both as reusable modifiers.*

---

## Drawing

`Canvas` gives you an area and a `DrawScope`. Coordinates are in **pixels**, with the origin at the top left:

```kotlin
@Composable
fun BarChart(values: List<Float>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(
        modifier.fillMaxWidth().height(160.dp).semantics {
            contentDescription = "Bar chart with ${values.size} values, highest ${values.maxOrNull() ?: 0f}"
        },
    ) {
        if (values.isEmpty()) return@Canvas
        val max = values.max().coerceAtLeast(1f)
        val gap = 4.dp.toPx()
        val barWidth = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, value ->
            val h = size.height * value / max
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
        }
    }
}
```

- `size` is the area. `4.dp.toPx()` converts.
- Theme colours are composables. Read them *before* the `Canvas`.
- A drawing means nothing to a screen reader, so describe it.

There are `drawLine`, `drawCircle`, `drawArc`, `drawPath`, `drawImage`, and `drawText` together with a `TextMeasurer`:

```kotlin
@Composable
fun Gauge(fraction: Float) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleLarge
    val track = MaterialTheme.colorScheme.surfaceVariant
    val bar = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(120.dp)) {
        val stroke = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
        val inset = stroke.width / 2
        val area = Size(size.width - stroke.width, size.height - stroke.width)
        drawArc(track, 135f, 270f, useCenter = false, Offset(inset, inset), area, style = stroke)
        drawArc(bar, 135f, 270f * fraction, useCenter = false, Offset(inset, inset), area, style = stroke)
        val text = measurer.measure("${(fraction * 100).toInt()} %", style)
        drawText(text, topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f))
    }
}
```

---

## Drawing on something else

These modifiers add to an existing element:

- **`drawBehind { }`** paints behind the content.
- **`drawWithContent { }`** lets you decide when `drawContent()` happens, for overlays and masks.
- **`drawWithCache { }`** keeps expensive objects, such as paths and brushes, until the size changes.

```kotlin
fun Modifier.dashedBorder(color: Color, width: Dp = 2.dp, radius: Dp = 8.dp): Modifier = drawWithCache {
    val stroke = Stroke(
        width = width.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
    )
    onDrawBehind {
        drawRoundRect(color, style = stroke, cornerRadius = CornerRadius(radius.toPx()))
    }
}
```

> ⚠️ **Gotcha:** The drawing block runs at every frame while something moves. Don't create a `Path`, a `Brush` or a list in it. That's what `drawWithCache` is for.

If you need several layers with blend modes, add `Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)`. Otherwise, `BlendMode.Clear` punches a black hole into the window.

---

## A layout of your own

A layout does what chapter 10 describes: measure each child with constraints, choose its own size, and place the children. This one puts items in columns, always in the shortest:

```kotlin
@Composable
fun StaggeredColumns(columns: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val columnWidth = constraints.maxWidth / columns
        val childConstraints = constraints.copy(minWidth = columnWidth, maxWidth = columnWidth, minHeight = 0)
        val heights = IntArray(columns)
        val positions = ArrayList<IntOffset>(measurables.size)

        val placeables = measurables.map { measurable ->
            val placeable = measurable.measure(childConstraints)
            val column = heights.indices.minBy { heights[it] }
            positions += IntOffset(column * columnWidth, heights[column])
            heights[column] += placeable.height
            placeable
        }

        val height = heights.max().coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { i, placeable -> placeable.placeRelative(positions[i]) }
        }
    }
}
```

- **Measure each child once.** Measuring it twice throws.
- **`placeRelative`** mirrors in right-to-left languages, `place` doesn't.
- **Respect the constraints**, for your own size as well.
- `constraints.maxWidth` can be `Constraints.Infinity`, in a horizontally scrolling parent. Decide what should happen then.

For a single element, a modifier is enough:

```kotlin
fun Modifier.square(): Modifier = layout { measurable, constraints ->
    val side = minOf(constraints.maxWidth, constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(maxWidth = side, maxHeight = side))
    val size = maxOf(placeable.width, placeable.height)
    layout(size, size) {
        placeable.placeRelative((size - placeable.width) / 2, (size - placeable.height) / 2)
    }
}
```

If the *content* depends on the size, there's `SubcomposeLayout`, which `BoxWithConstraints` and `LazyColumn` are built on. It's more expensive, so look for another way first.

---

## Modifiers with state

A modifier function that isn't a composable can't `remember`. For anything with state, coroutines or access to the theme, write a `Modifier.Node`, a small class that lives as long as the element:

```kotlin
private class PressScaleNode(
    private var interactions: InteractionSource,
    var pressedScale: Float,
) : Modifier.Node(), LayoutModifierNode {
    private val scale = Animatable(1f)
    private var job: Job? = null

    override fun onAttach() = observe()

    fun update(newInteractions: InteractionSource, newScale: Float) {
        pressedScale = newScale
        if (newInteractions != interactions) {
            interactions = newInteractions
            observe()
        }
    }

    private fun observe() {
        job?.cancel()
        job = coroutineScope.launch {
            interactions.interactions.collectLatest { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> scale.animateTo(pressedScale)
                    is PressInteraction.Release, is PressInteraction.Cancel -> scale.animateTo(1f)
                }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) { scaleX = scale.value; scaleY = scale.value }
        }
    }
}

private data class PressScaleElement(
    val interactions: InteractionSource,
    val pressedScale: Float,
) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(interactions, pressedScale)
    override fun update(node: PressScaleNode) = node.update(interactions, pressedScale)
}

fun Modifier.pressScale(interactions: InteractionSource, pressedScale: Float = 0.95f): Modifier =
    this then PressScaleElement(interactions, pressedScale)

@Composable
fun PressableCard(onClick: () -> Unit, content: @Composable () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressScale(interactions)
            .clickable(interactions, indication = ripple(), onClick = onClick),
    ) { content() }
}
```

The *element* is a cheap description that's created at each recomposition and compared, which is why it's a data class. The *node* stays.

> ⚠️ **Gotcha:** The modifier listens to the *interactions* that `clickable` reports, and doesn't look at touches itself. A second gesture detector, such as `detectTapGestures`, competes with `clickable`: whichever is further inside consumes the touch, and the other one never hears of it.

> **In older code** you'll see `Modifier.composed { }` for this. It's slower, and no longer recommended.

You won't need this often. Combining existing modifiers in a function covers most cases.

---

## Rules of thumb

- `drawBehind` before `Canvas`, `Canvas` before a library.
- No allocation in the drawing block.
- `dp` outside, pixels inside, converted once.
- A layout measures each child once and respects its constraints.
- `placeRelative`, unless it's really about left and right.
- Every drawing has a `contentDescription`.
