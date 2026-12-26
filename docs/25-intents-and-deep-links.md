# 25 — Intents and deep links

*After this chapter you can open other apps and get results back, let links open the right screen of yours, and keep strangers from misusing your entry points.*

---

## Intents

An intent is a message to the system: "somebody please do this". An **explicit** one names the component, and is for your own app. An **implicit** one describes an action, and the system finds an app for it:

```kotlin
fun Context.openWebPage(url: String) {
    startActivitySafely(Intent(Intent.ACTION_VIEW, url.toUri()))
}

fun Context.composeEmail(to: String, subject: String) {
    val intent = Intent(Intent.ACTION_SENDTO, "mailto:".toUri())
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
        .putExtra(Intent.EXTRA_SUBJECT, subject)
    startActivitySafely(intent)
}

fun Context.startActivitySafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "No app can open this", Toast.LENGTH_SHORT).show()
    }
}
```

> ⚠️ **Gotcha:** There may be no app for it, not even a browser: on a TV, on a managed work phone. Then `startActivity` throws. Always catch `ActivityNotFoundException`.

Don't ask in advance with `resolveActivity`. Since Android 11, an app doesn't see which others are installed, unless it declares its interest under `<queries>` in the manifest. Just trying needs no declaration.

---

## Getting a result

Activity result contracts describe what goes in and what comes out:

```kotlin
@Composable
fun PickDocument(onPicked: (Uri) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) onPicked(uri)
    }
    Button(onClick = { launcher.launch(arrayOf("text/plain", "text/markdown")) }) { Text("Import") }
}
```

| Contract | Does |
|---|---|
| `PickVisualMedia` | photos and videos |
| `OpenDocument`, `CreateDocument` | documents |
| `TakePicture` | a photo with the camera app |
| `RequestPermission` | a permission |
| `StartActivityForResult` | any intent |

`null` or `false` means that the user backed out. That's not an error.

The callback also works if your process was killed in the meantime, which is quite likely while a camera app is running. But then your variables are gone. Keep what the callback needs in `rememberSaveable`.

---

## Receiving intents

An intent filter makes your activity available to others. For receiving shared text:

```xml
<activity android:name=".MainActivity" android:exported="true" android:launchMode="singleTop">
    <intent-filter>
        <action android:name="android.intent.action.SEND" />
        <category android:name="android.intent.category.DEFAULT" />
        <data android:mimeType="text/plain" />
    </intent-filter>
</activity>
```

The intent arrives in two ways: in `onCreate` if the activity is new, and through a listener if it's already running. Handle both, and turn the intent into a *destination* right away:

```kotlin
@Serializable sealed interface Destination : NavKey
@Serializable data object Home : Destination
@Serializable data class Detail(val id: Long) : Destination
@Serializable data class NewNote(val text: String) : Destination

fun Intent.toDestination(): Destination? = when (action) {
    Intent.ACTION_SEND -> getStringExtra(Intent.EXTRA_TEXT)?.let { NewNote(it.take(10_000)) }
    Intent.ACTION_VIEW -> data?.toDestination()
    else -> null
}

fun Uri.toDestination(): Destination? {
    if (scheme != "https" || host != "notes.example.com") return null
    val segments = pathSegments
    return when {
        segments.isEmpty() -> Home
        segments.size == 2 && segments[0] == "note" -> segments[1].toLongOrNull()?.let { Detail(it) }
        else -> null
    }
}

"https://notes.example.com/note/42".toUri().toDestination()      // => Detail(id=42)
"https://notes.example.com/note/x".toUri().toDestination()       // => null
"https://evil.example.com/note/42".toUri().toDestination()       // => null
```

```kotlin
class LinkActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = if (savedInstanceState == null) intent.toDestination() else null

        setContent {
            val backStack = rememberNavBackStack(*listOfNotNull(Home, start).toTypedArray<NavKey>())

            DisposableEffect(Unit) {
                val listener = Consumer<Intent> { new -> new.toDestination()?.let { backStack.add(it) } }
                addOnNewIntentListener(listener)
                onDispose { removeOnNewIntentListener(listener) }
            }
            AppNavigation(backStack)
        }
    }
}
```

- **`savedInstanceState == null`**: after a rotation, the activity gets the same intent once more. Without the check, the link opens again each time.
- **`Home` below the target**, so that back leads into the app instead of out of it.

Because parsing is a pure function, it's easy to test.

---

## Deep links to your website

For `https` links to open your app directly, without a dialog, prove that the site is yours. This is called an **App Link**.

```xml
<intent-filter android:autoVerify="true">
    <action android:name="android.intent.action.VIEW" />
    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />
    <data android:scheme="https" android:host="notes.example.com" />
</intent-filter>
```

And on the server, at `https://notes.example.com/.well-known/assetlinks.json`:

```json
[{
  "relation": ["delegate_permission/common.handle_all_urls"],
  "target": {
    "namespace": "android_app",
    "package_name": "com.example.notes",
    "sha256_cert_fingerprints": ["AB:CD:..."]
  }
}]
```

The fingerprint is that of the key which *users'* installations are signed with. With Play App Signing that's Google's key, and you find it in the Play console, not on your computer (chapter 38). This is the most frequent reason why it doesn't work.

```sh
adb shell pm get-app-links com.example.notes                 # should say "verified"
adb shell pm verify-app-links --re-verify com.example.notes
adb shell am start -a android.intent.action.VIEW -d "https://notes.example.com/note/42"
```

A scheme of your own, `notes://note/42`, needs no server. But any other app can claim the same one. Never use it for logins or secrets.

---

## Security

An exported activity is a public interface. Anyone on the device can call it, with anything in it.

- **`exported="false"`** for everything that doesn't have to be reachable.
- **Treat extras and URIs as user input.** Check the host, parse numbers safely, limit lengths.
- **Don't act, only show.** A link may open a note, but not delete it. Actions need a confirmation in your UI.
- **Never start an intent that you got in an extra.** That lends your rights to a stranger.
- **`PendingIntent`s are immutable**: `PendingIntent.FLAG_IMMUTABLE`, with an explicit intent inside (chapter 29).

---

## Rules of thumb

- Catch `ActivityNotFoundException` whenever you leave your app.
- Contracts for results, and `rememberSaveable` for what the callback needs.
- Intent in, destination out, in one pure function with tests.
- Handle the new intent as well as the first one, and neither twice.
- `https` links with verification rather than your own scheme.
- Everything that comes from outside is untrusted.
