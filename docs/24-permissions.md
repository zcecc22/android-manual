# 24 — Permissions

*After this chapter you can ask for a permission at the right moment, deal with a no, and avoid needing one in the first place.*

---

## First: do you need it?

Each request is an occasion to say no, and many permissions have an alternative in which the user picks *one* thing instead of opening everything:

| Instead of | Use |
|---|---|
| reading all photos | the photo picker (chapter 31) |
| access to files | the document picker (chapter 31) |
| `CAMERA`, for a single picture | the camera app: `ActivityResultContracts.TakePicture` |
| `READ_CONTACTS` | the contact picker. Since Android 17 it returns only the chosen fields <!-- API 37+ --> |
| precise location | `ACCESS_COARSE_LOCATION` |
| a scan of the local network | the dialog of `NsdManager` <!-- API 37+ --> |
| reading one-time passwords from SMS | Google's SMS Retriever, or autofill |

---

## Two kinds

- **Install-time** permissions, such as `INTERNET`, are granted without a question. Declaring them is enough.
- **Runtime** permissions, such as `CAMERA`, `RECORD_AUDIO`, location and `POST_NOTIFICATIONS`, must be declared *and* requested. The user can take them back at any time.

```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-feature android:name="android.hardware.camera" android:required="false" />
```

The `uses-feature` line matters for the store. Without it, Google Play assumes that a camera is required, and hides the app from devices that have none.

---

## Asking

```kotlin
fun Context.has(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun ScanButton(onScan: () -> Unit) {
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) onScan()
    }

    Column {
        Button(
            onClick = {
                if (context.has(Manifest.permission.CAMERA)) onScan()
                else launcher.launch(Manifest.permission.CAMERA)
            },
        ) { Text("Scan a code") }

        if (denied) {
            Text("Scanning needs the camera. You can also type in the code.")
            TextButton(onClick = { context.openAppSettings() }) { Text("Open settings") }
        }
    }
}

fun Context.openAppSettings() {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
}
```

The pattern: **ask when the user taps on something that needs it.** They then know why. A series of dialogs at the first start gets refusals.

For several at once there's `RequestMultiplePermissions`, which returns a map.

---

## After a no

After the second refusal, the system doesn't show its dialog any more. The launcher then returns `false` at once, without anything being visible. So:

- **Always show something** after a refusal. Otherwise, the button seems broken.
- **Offer a way without** the permission, if there is one.
- **Offer the settings**, where the user can change their mind.

`shouldShowRequestPermissionRationale(...)` returns `true` after the first refusal. That's the moment for a sentence of explanation before you ask again:

```kotlin
sealed interface CameraAccess {
    data object Granted : CameraAccess
    data object Explain : CameraAccess
    data object Ask : CameraAccess
}

fun Activity.cameraAccess(): CameraAccess = when {
    has(Manifest.permission.CAMERA) -> CameraAccess.Granted
    shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) -> CameraAccess.Explain
    else -> CameraAccess.Ask
}
```

> ⚠️ **Gotcha:** `false` from `shouldShowRequestPermissionRationale` means two opposite things: never asked, or refused for good. You can't tell them apart by this alone. In the callback of the launcher, however, `false` together with `granted == false` does mean refused for good (or that the dialog was dismissed).

---

## Permissions come and go

- A permission can be revoked in the settings. That kills your process.
- *Only this time* ends shortly after the app leaves the screen.
- If an app isn't used for months, the system takes its permissions back.

So check **each time** before you use it, never store the answer, and check again when the user returns from the settings:

```kotlin
@Composable
fun rememberHasPermission(permission: String): Boolean {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.has(permission)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = context.has(permission) }
    return granted
}
```

---

## Special cases

**Notifications.** Since Android 13, `POST_NOTIFICATIONS` is a runtime permission. Ask when the user turns on something that notifies, such as a reminder (chapter 29). <!-- API 33+ -->

**Location.** Request `ACCESS_COARSE_LOCATION` and `ACCESS_FINE_LOCATION` together. The user can choose *approximate*, so cope with getting only the first. `ACCESS_BACKGROUND_LOCATION` has to be requested separately and later, and the store demands a justification.

**Local network.** For apps that target API 37, `ACCESS_LOCAL_NETWORK` guards every connection to a device in the same network (chapter 19). It's in the group *Nearby devices*. If the user has already granted another permission of that group, they aren't asked again. <!-- API 37+ -->

```kotlin
fun Context.mayUseLocalNetwork(): Boolean =
    Build.VERSION.SDK_INT < 37 || has("android.permission.ACCESS_LOCAL_NETWORK")
```

**Photos.** With `READ_MEDIA_IMAGES`, the user can choose to share only *some* pictures. Unless you're writing a gallery, use the picker.

**Special access**, such as exact alarms or drawing over other apps, isn't granted in a dialog but on a page of the settings. For each there's an intent and a check of its own, for example `AlarmManager.canScheduleExactAlarms()` (chapter 30).

---

## Testing

```sh
adb shell pm grant com.example.notes android.permission.CAMERA
adb shell pm revoke com.example.notes android.permission.CAMERA
adb shell pm reset-permissions
```

Go through all the paths: granted, refused once, refused for good, revoked while the app is in the background.

---

## Rules of thumb

- The best permission is the one you don't need. Look for a picker.
- Ask in context, one at a time.
- After a refusal, the feature degrades, and the app says so.
- Check before every use, and again on `ON_RESUME`.
- Declare hardware with `required="false"` if the app works without it.
