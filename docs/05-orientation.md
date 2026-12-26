# 05 — Orientation

*After this chapter you can explain what an Android app is made of, build a small one, put it on a device, and tell current advice from the outdated kind.*

---

## No `main`

An Android app isn't a program that starts, runs and ends. It's a set of **components** that the system starts when they're needed: because the user taps an icon, because another app shares a photo, because a timer goes off at night.

| Component | Is | Chapter |
|---|---|---|
| **Activity** | an entry point with a window, for the UI | 07 |
| **Service** | an entry point without UI, for work that has to go on | 28 |
| **Broadcast receiver** | an entry point for an event, such as "the device has booted" | 30 |
| **Content provider** | an entry point for other apps to read your data | 31 |

They're declared in a file, `AndroidManifest.xml`, which the system reads without running your code. All of them normally live in one process. The system creates the process when the first component is needed and kills it, *without notice*, when it wants the memory back.

> **Coming from backend work:** Think of a serverless function with a UI. You don't control when an instance starts or ends, memory is only a cache, and everything that matters has to be in storage.

> **Coming from web/React:** It's closer to a tab on a phone than to one on a desktop. In the background, it can be discarded at any time, and must look unchanged when the user returns.

Most of the trouble people have with Android comes from fighting this. Chapter 07 covers it in full.

---

## The smallest app

Three files matter. The manifest says that there's an activity, and that it goes in the launcher:

```xml
<!-- app/src/main/AndroidManifest.xml -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application
        android:label="Notes"
        android:theme="@android:style/Theme.Material.Light.NoActionBar">
        <activity android:name=".MainActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

The code says what's in it:

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Greeting()
            }
        }
    }
}

@Composable
fun Greeting() {
    var count by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.safeDrawingPadding().padding(16.dp)) {
        Text("Hello, Android")
        Button(onClick = { count++ }) {
            Text("Tapped $count times")
        }
    }
}
```

And the build file, `app/build.gradle.kts`, is the subject of chapter 06.

The UI is written in **Jetpack Compose**: functions marked `@Composable` that describe the screen for the current state. When `count` changes, the parts that read it run again. There are no layout files and no `findViewById`.

---

## Tools

You need the Android SDK and a JDK, version 17 or later. Android Studio brings both. With the command line alone it works as well:

```sh
./gradlew installDebug          # build and install on the connected device
./gradlew testDebugUnitTest     # run the local tests
./gradlew lintDebug             # static analysis, worth reading
```

`adb` talks to the device or emulator:

```sh
adb devices                                                 # what's connected
adb shell am start -n com.example.notes/.MainActivity       # start an activity
adb logcat --pid=$(adb shell pidof -s com.example.notes)    # the app's log
adb shell pm clear com.example.notes                        # wipe its data
```

On a phone, enable developer mode by tapping the build number seven times in the settings, then switch on USB debugging.

---

## Versions

Android versions have a name for people and an **API level** for programmers. Android 17 is API level 37. Since Android 16, an API level can also have minor releases that add APIs without changing behaviour. <!-- API 36+ --> Three numbers in your build file refer to them:

| | Means | Set it to |
|---|---|---|
| `compileSdk` | which APIs the compiler knows | the newest, always |
| `targetSdk` | which behaviour changes you've dealt with | the newest, after testing |
| `minSdk` | the oldest version you'll install on | a decision about your users |

`targetSdk` is the interesting one. When the platform changes a rule, it does so only for apps that target the new version. Raising it by one means reading a list of changes and testing. Google Play demands a recent value, so you'll do this every year.

This manual compiles against 37.2, targets 37, and sets `minSdk` to 31 (Android 12). When something needs a newer version than that, it's marked, and in your code you check:

```kotlin
fun supportsPredictiveBack() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
```

Lint reports calls that your `minSdk` doesn't have.

---

## Platform and Jetpack

Two sets of libraries, which look alike:

- **The platform**, `android.*`: part of the operating system, in the version the device has.
- **Jetpack**, or AndroidX, `androidx.*`: libraries in your app, in the version you choose. Compose is one of them.

Prefer the Jetpack version when both exist. It behaves the same on all devices, and bugs get fixed without waiting for a system update.

This manual uses only the platform, Jetpack and Kotlin's own libraries. In real projects you'll meet a few others at every turn: **Hilt** for dependency injection, **OkHttp**, **Retrofit** and **Ktor** for networking, **Coil** for images. Chapters 19 and 20 show what they do for you.

---

## Reading older code

Android is old, and search results are older. If you see something from the left column, look for the right one:

| Older | Current | Chapter |
|---|---|---|
| Java, XML layouts, `findViewById`, View Binding | Kotlin and Compose | 08 |
| Fragments | composable screens | 13 |
| Navigation Compose with `NavController` | Navigation 3 | 13 |
| `LiveData`, RxJava | `StateFlow` | 12 |
| `AsyncTask`, `Handler`, threads | coroutines | 15 |
| `androidx.room` (Room 2), `SQLiteOpenHelper` | `androidx.room3` | 17 |
| `SharedPreferences` | DataStore | 18 |
| `IntentService`, `JobScheduler` | WorkManager | 27 |
| `startActivityForResult`, `onRequestPermissionsResult` | activity result contracts | 24, 25 |
| `onBackPressed` | `BackHandler` | 13 |
| kapt | KSP | 06 |
| the `org.jetbrains.kotlin.android` plugin | built into the Android Gradle plugin | 06 |

---

## Rules of thumb

- Your app doesn't decide when it runs. Design for being killed.
- Memory is a cache. What must last goes to storage.
- `compileSdk` newest, `targetSdk` newest after testing, `minSdk` a business decision.
- Jetpack over platform when both offer it.
- Look at the date of anything you read about Android.
