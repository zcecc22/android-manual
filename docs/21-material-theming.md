# 21 — Material theming

*After this chapter you can give an app its own look in light and dark, with colours, type and shapes defined once, and every component following them.*

---

## The theme is a composable

`MaterialTheme` provides colours, typography, shapes and motion to everything inside:

```kotlin
private val Light = lightColorScheme(
    primary = Color(0xFF3A5F0B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBBF187),
    onPrimaryContainer = Color(0xFF0E2000),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA0D46E),
    onPrimary = Color(0xFF1C3700),
    primaryContainer = Color(0xFF2A4F00),
    onPrimaryContainer = Color(0xFFBBF187),
)

@Composable
fun NotesTheme(
    dark: Boolean = isSystemInDarkTheme(),
    dynamic: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colors = when {
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = colors, typography = NotesTypography, shapes = NotesShapes, content = content)
}
```

Wrap the whole app in it, and every preview as well.

**Dynamic colour** derives the scheme from the user's wallpaper. It works on all versions this manual supports. Decide whether your app should look like the phone or like your brand. `dynamic = false` is a legitimate answer.

---

## Colours have roles

You never write `Color(0xFF3A5F0B)` in a screen. You name what the colour is *for*, and the theme knows the value in light and dark:

| Role | For |
|---|---|
| `primary` / `onPrimary` | the main action, and what's on top of it |
| `primaryContainer` / `onPrimaryContainer` | highlighted areas |
| `secondary...`, `tertiary...` | less prominent accents |
| `surface` / `onSurface` | backgrounds and text |
| `surfaceContainerLow` … `Highest` | cards and bars, raised step by step |
| `onSurfaceVariant` | secondary text and icons |
| `error` / `onError` | problems |
| `outline`, `outlineVariant` | borders and dividers |

They come in pairs. Content on `x` takes the colour `onX`, which guarantees the contrast:

```kotlin
@Composable
fun Badge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,      // sets onTertiaryContainer for the text
        shape = MaterialTheme.shapes.small,
    ) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}
```

`Surface` provides the matching content colour to its children. A `Box` with a `background` doesn't, so your text might be dark on dark.

You don't pick thirty colours by hand. The [Material Theme Builder](https://material-foundation.github.io/material-theme-builder/) generates both schemes from one or two, with sufficient contrast, and exports Kotlin.

---

## Typography

Fifteen styles, from `displayLarge` to `labelSmall`. Change what you need:

```kotlin
val NotesTypography = Typography().let { base ->
    base.copy(
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(lineHeight = 26.sp),
    )
}
```

| Style | Typical use |
|---|---|
| `headlineSmall` | title of a screen |
| `titleLarge`, `titleMedium` | title of a section or a card |
| `bodyLarge`, `bodyMedium` | running text |
| `labelLarge` | buttons |
| `labelSmall` | captions |

For your own font, put the files into `res/font` and set the `fontFamily`:

```kotlin
val Serif = FontFamily(
    Font(R.font.notes_regular, FontWeight.Normal),
    Font(R.font.notes_bold, FontWeight.Bold),
)
```

Always use `sp`, never a fixed height around text. Users do set the font to twice the size (chapter 26).

---

## Shapes

```kotlin
val NotesShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
)
```

Buttons, cards, sheets and dialogs take their corners from here.

---

## Your own values

The scheme has no `success` and no `spacing`. Extend it with a `CompositionLocal`, and make it available next to the others:

```kotlin
@Immutable
data class ExtraColors(val success: Color, val onSuccess: Color)

val LocalExtraColors = staticCompositionLocalOf<ExtraColors> { error("no NotesTheme above") }

val MaterialTheme.extraColors: ExtraColors
    @Composable @ReadOnlyComposable
    get() = LocalExtraColors.current

@Composable
fun ProvideExtras(dark: Boolean, content: @Composable () -> Unit) {
    val extras = if (dark) ExtraColors(Color(0xFF7BDB8A), Color(0xFF00391A))
                 else ExtraColors(Color(0xFF1B6D32), Color.White)
    CompositionLocalProvider(LocalExtraColors provides extras, content = content)
}
```

`staticCompositionLocalOf` is for values that practically never change. When they do, everything below is redone. For values that change more often, there's `compositionLocalOf`.

Spacing doesn't have to be in the theme. An `object Spacing { val small = 8.dp }` does the job.

---

## Material 3 Expressive

The current stage of Material 3 brings livelier shapes, springy motion and new components, such as button groups, toolbars and loading indicators. You turn it on with one function:

```kotlin
@Composable
fun ExpressiveTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(colorScheme = Light, typography = NotesTypography, content = content)
}
```

The difference is mostly in the `motionScheme`, from which the components take their animations. In your own, use `MaterialTheme.motionScheme.defaultSpatialSpec()` so that they match (chapter 34).

Parts of it still require `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`. Such an API can change with any update, so keep it in one place.

---

## Adjusting a component

In this order:

1. The theme, if it should be so everywhere.
2. The component's parameters: `colors = ButtonDefaults.buttonColors(...)`, `shape`, `contentPadding`.
3. A wrapper of your own, if you need the same adjustment twice.
4. Building it yourself from `Surface` and `Row`, when the design has nothing to do with Material.

```kotlin
@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ),
    ) { Text(text) }
}
```

`XxxDefaults` exists for every component, and shows you what can be set.

---

## Dark mode setting

Offer *System*, *Light* and *Dark*, store the choice in DataStore (chapter 18), and pass the result to `NotesTheme(dark = ...)`. Also tell the system, so that the splash screen and the system bars match from the first frame:

```kotlin
fun Context.setNightMode(mode: Int) {
    getSystemService<UiModeManager>()?.setApplicationNightMode(mode)    // e.g. UiModeManager.MODE_NIGHT_YES
}
```

The system remembers that. If this is your only way of switching, you need no setting of your own, because `isSystemInDarkTheme()` follows it.

---

## Rules of thumb

- No colour literals outside the theme file.
- Always pairs: `x` and `onX`. `Surface` sees to it.
- Text styles from the theme, adjusted with `copy`.
- Change the theme before the component, and the component before you build your own.
- Look at each screen in dark mode and with large text, in a preview.
