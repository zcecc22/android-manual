# 14 — Resources and configuration changes

*After this chapter you can translate an app, support dark mode, large text and different screens through resources, and keep up when the configuration changes under a running app.*

---

## What resources are for

Everything in `res/` is compiled into the app and gets an ID in the generated class `R`. The point is that you can provide **alternatives**, and the system picks the one that matches the device:

```
res/
├── values/strings.xml            default
├── values-de/strings.xml         German
├── values-night/themes.xml       dark mode
├── values-w600dp/dimens.xml      windows at least 600 dp wide
├── drawable/share.xml            vector drawables
├── mipmap-anydpi/ic_launcher.xml the launcher icon
├── font/  raw/  xml/
```

With Compose you need fewer of them than before. Colours, sizes and shapes live in Kotlin (chapter 21). What's left are strings, icons, the launcher icon, and a few XML files that the system reads.

---

## Strings

```xml
<resources>
    <string name="app_name">Notes</string>
    <string name="greeting">Hello, %1$s</string>
    <plurals name="note_count">
        <item quantity="one">%d note</item>
        <item quantity="other">%d notes</item>
    </plurals>
</resources>
```

```kotlin
@Composable
fun Header(name: String, count: Int) {
    Text(stringResource(R.string.greeting, name))
    Text(pluralStringResource(R.plurals.note_count, count, count))
}
```

The number appears twice: the first selects the form, the second fills in the `%d`.

Outside a composable, use `context.getString(...)`:

```kotlin
context.getString(R.string.greeting, "Ada")                       // => "Hello, Ada"
context.resources.getQuantityString(R.plurals.note_count, 1, 1)   // => "1 note"
context.resources.getQuantityString(R.plurals.note_count, 5, 5)   // => "5 notes"
```

- **Whole sentences with placeholders.** Never glue fragments together, since the word order differs between languages. Numbered placeholders, `%1$s`, can be moved around.
- **Plurals through `<plurals>`**, not with an `if (n == 1)`. Some languages have four forms.
- **Escape** `'` as `\'` in XML.
- **Format numbers and dates** with the user's locale: `NumberFormat.getInstance()`, `DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)`.

> ⚠️ **Gotcha:** A view model that turns a resource into a `String` keeps the old language when the user changes it. Pass the ID, or a type, to the UI:
>
> ```kotlin
> data class Message(@param:StringRes val text: Int, val args: List<Any> = emptyList())
>
> @Composable
> fun Message.asString() = stringResource(text, *args.toTypedArray())
> ```

### Languages per app

Users can choose a language for each app in the settings. For the list to appear there, have the build generate it:

```kotlin
// app/build.gradle.kts
android {
    androidResources { generateLocaleConfig = true }
}
```

A file `res/resources.properties` with `unqualifiedResLocale=en-US` states the language of your default strings.

---

## Images

- **Vector drawables** for icons. One XML file for all densities.
- **WebP or PNG** for bitmaps, in `drawable-xxhdpi` and so on, or in `drawable-nodpi` if one size will do.

```kotlin
@Composable
fun ShareIcon() {
    Icon(
        painter = painterResource(R.drawable.share),
        contentDescription = stringResource(R.string.share),
        tint = MaterialTheme.colorScheme.primary,
    )
}
```

`Icon` paints in a single colour. `Image` shows the picture as it is. The description is for screen readers. Pass `null` if the image is decoration (chapter 26).

The launcher icon is an **adaptive icon**: a foreground and a background layer, plus a monochrome one for themed icons. Android Studio's *Image Asset* wizard creates the files.

---

## Dark mode

Compose follows the system through the theme (chapter 21). You need a resource only for what's visible *before* your code runs, the window's background during start-up:

```xml
<!-- values/themes.xml -->
<style name="Theme.Notes" parent="android:Theme.Material.Light.NoActionBar" />

<!-- values-night/themes.xml -->
<style name="Theme.Notes" parent="android:Theme.Material.NoActionBar" />
```

Without this, the app flashes white at night when it starts.

---

## The configuration

The things resources are selected by make up the **configuration**: language, night mode, window size, font scale, density. When it changes, the activity is recreated (chapter 07). In Compose you can read it:

```kotlin
@Composable
fun Info() {
    val config = LocalConfiguration.current
    val dark = isSystemInDarkTheme()
    val scale = LocalDensity.current.fontScale
    Text("${config.locales[0]} dark=$dark text=$scale")
}
```

Use it sparingly. For sizes, ask for the window's size class instead of `screenWidthDp` (chapter 33), as your window is often not the whole screen.

> ⚠️ **Gotcha:** `context.getString(...)` within a composable isn't observed. If the configuration changes without the activity being recreated, the text stays as it was. Use `stringResource`, or `LocalResources.current`. Lint warns about it.

### Locking the orientation

Don't. On windows with a smallest width of 600 dp or more, the system ignores `android:screenOrientation`, `resizeableActivity` and the aspect ratio limits. When targeting API 36 there was a way to opt out. When targeting 37, there no longer is. <!-- API 37+ --> Your app will be run on tablets, foldables and in desktop windows of any shape.

---

## Raw files

`res/raw/` is for files with an ID, and `assets/` for files with paths and folders:

```kotlin
fun Context.readAsset(path: String): String =
    assets.open(path).bufferedReader().use { it.readText() }
```

Both are read-only and are packed into the app. Large data makes every download and update larger.

---

## Testing the alternatives

- Previews with `locale`, `fontScale` and `uiMode` (chapter 08).
- The developer option *Force RTL layout direction*.
- Pseudolocales: with `isPseudoLocalesEnabled = true` in the debug build type, the languages *en-XA* and *ar-XB* appear. They lengthen all texts, and whatever stays unchanged is hard-coded.

---

## Rules of thumb

- Every text that a user sees is in `strings.xml`. Do it from the first day.
- Whole sentences, numbered placeholders, `<plurals>`.
- Resolve strings in the UI, not in the view model.
- Vector drawables for icons, exported from Material Symbols.
- No locked orientation, no assumptions about the size of the screen.
- Test with large text, a long language and right-to-left.
