# 36 — Views interop

*After this chapter you can use an old-style View in a Compose screen, put Compose into an existing View-based app, and migrate step by step.*

---

## Two systems

Before Compose, the UI consisted of `View` objects, usually described in XML. Both systems run in the same window and can be nested in either direction. You need this for two reasons: some things exist only as a `View`, such as `WebView`, maps and the camera preview in places, or you're working on an app that's older than Compose.

---

## A View in Compose

```kotlin
@Composable
fun DateChooser(onDate: (Int, Int, Int) -> Unit, modifier: Modifier = Modifier) {
    val currentOnDate by rememberUpdatedState(onDate)
    AndroidView(
        factory = { context ->
            CalendarView(context).apply {
                setOnDateChangeListener { _, year, month, day -> currentOnDate(year, month + 1, day) }
            }
        },
        modifier = modifier,
    )
}

@Composable
fun HtmlText(html: String, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { TextView(it) },
        update = { view -> view.text = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT) },
        modifier = modifier,
    )
}
```

- **`factory`** creates the view, once. Set listeners here.
- **`update`** runs after creation and whenever state that it reads changes. Set values here.
- **`onRelease`** is called when it's removed for good.

The view keeps its own state: scroll position, text. Compose knows nothing about that. For two-way exchange, set the value in `update` only if it's different. Otherwise, listener and `update` trigger each other for ever.

In a `LazyColumn`, pass `onReset` as well, even an empty one. Then views are reused instead of being created for each row.

---

## Example: a WebView

`WebView` is a browser within your app. It's powerful, and by its nature the largest gap in its security:

```kotlin
@Composable
fun HelpPage(url: String, modifier: Modifier = Modifier) {
    var view by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }

    BackHandler(enabled = canGoBack) { view?.goBack() }

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                        if (request.url.host == "help.example.com") return false
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, request.url))
                        } catch (e: ActivityNotFoundException) {
                            Log.w("HelpPage", "no app for this link", e)
                        }
                        return true                       // everything else goes to the browser
                    }
                    override fun doUpdateVisitedHistory(v: WebView, url: String?, isReload: Boolean) {
                        canGoBack = v.canGoBack()
                    }
                }
                view = this
            }
        },
        update = { if (it.url == null) it.loadUrl(url) },
        onRelease = { it.destroy() },
        modifier = modifier,
    )
}
```

- JavaScript is off unless you set `settings.javaScriptEnabled = true`. Do that only for pages you control.
- `addJavascriptInterface` gives every script on the page access to your object.
- For foreign pages, open the browser or a *Custom Tab* instead. The user is logged in there and sees the address.

---

## Compose in a View-based app

An activity calls `setContent`, and is done. In a fragment, or within an XML layout, use a `ComposeView`:

```kotlin
class NotesFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { NotesTheme { NotesApp() } }
        }
}
```

The strategy is important in fragments. A fragment's view is destroyed before the fragment itself, for instance on the back stack, and the composition has to end with the *view*.

As a component for others, derive from `AbstractComposeView`. To those using it, it looks like any view:

```kotlin
class RatingView(context: Context, attrs: AttributeSet? = null) : AbstractComposeView(context, attrs) {
    var stars by mutableIntStateOf(0)

    @Composable
    override fun Content() { NotesTheme { Text("★".repeat(stars)) } }
}
```

---

## Reading View code

If you've never worked with it, this is what you need to find your way around:

| Views | Compose |
|---|---|
| `res/layout/*.xml`, `LinearLayout` | `Column`, `Row` |
| `FrameLayout` | `Box` |
| `ConstraintLayout` | nested rows and columns, or `ConstraintLayout` for Compose |
| `RecyclerView` with `Adapter` and `ViewHolder` | `LazyColumn` |
| `findViewById`, View Binding | not needed |
| `Fragment` | a composable screen |
| `view.visibility = GONE` | `if` |
| `onSaveInstanceState` | `rememberSaveable` |
| `res/values/styles.xml` | `MaterialTheme` |
| Custom `View` with `onDraw`, `onMeasure` | `Canvas`, `Layout` |

The fundamental difference: a view *has* state and you change it, `textView.text = "x"`. A composable *is given* state.

---

## Migrating

1. **New screens** in Compose, from today.
2. **A shared theme** that takes the existing colours and fonts, so that nobody notices the difference.
3. **Small components** that appear in many places, as an `AbstractComposeView`.
4. **Whole screens** when they're being changed anyway. The view model stays: `StateFlow` works for both.
5. **Navigation last.** As long as there are fragments, their navigation stays in charge.

Don't rewrite everything at once. An app with both runs well for years.

---

## Rules of thumb

- `factory` to create, `update` to change, `onRelease` to clean up.
- No JavaScript in a `WebView`, unless the pages are your own.
- `DisposeOnViewTreeLifecycleDestroyed` in fragments.
- Migrate from the leaves up, or screen by screen, and navigation at the end.
