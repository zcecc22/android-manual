# 28 — Services and foreground work

*After this chapter you can keep something going that the user is aware of, such as playback or a recording, within the rules that current versions enforce.*

---

## What a service is

A component without UI. It isn't a thread: its callbacks run on the main thread. It isn't a separate process either. What it does is tell the system *that this process is doing something*, and raise its rank (chapter 07).

There are two kinds that you'd still write:

- **Foreground service**: shows a notification for as long as it runs. The user knows about it and can stop it.
- **Bound service**: offers functions to other components while they're connected to it.

A plain *background service*, started and left running, has been stopped by the system within a minute since Android 8. If you see one in a tutorial, the tutorial is old.

---

## Do you need one?

Mostly not. It's for activities that the user perceives as *going on now*: music, navigation, a call, a workout, a recording.

| Instead of a service for | Use |
|---|---|
| uploading and syncing | WorkManager (chapter 27) |
| a large download that the user has started | a user-initiated job: `JobInfo.Builder.setUserInitiated(true)` <!-- API 34+ --> |
| something at a certain time | an alarm (chapter 30) |
| finishing a write | an application scope (chapter 15) |

Google Play asks for a justification for each type of foreground service.

---

## Declaring it

Each one has a **type**, and each type its own permission:

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<application>
    <service
        android:name=".RecordingService"
        android:exported="false"
        android:foregroundServiceType="microphone" />
</application>
```

| Type | For | Conditions |
|---|---|---|
| `mediaPlayback` | playing in the background | |
| `microphone`, `camera` | recording, calls | needs the runtime permission |
| `location` | navigation, tracking | needs the location permission |
| `connectedDevice` | Bluetooth, USB, network devices | needs a matching permission |
| `health` | fitness tracking | |
| `dataSync`, `mediaProcessing` | transfers, conversion | six hours per day at most |
| `shortService` | a few moments, to finish something | about three minutes |
| `specialUse` | anything else | must be explained to the store |

---

## A recording service

```kotlin
class RecordingService : LifecycleService() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            else -> begin()
        }
        return START_NOT_STICKY
    }

    private var recording: Job? = null

    private fun begin() {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, recordingNotification(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
        if (recording?.isActive == true) return       // started twice
        recording = lifecycleScope.launch { record() }
        running.value = true
    }

    private suspend fun record() { delay(1.minutes) }

    override fun onDestroy() {
        running.value = false
        super.onDestroy()             // cancels lifecycleScope
    }

    companion object {
        const val ACTION_STOP = "com.example.notes.STOP"
        private const val NOTIFICATION_ID = 1
        val running = MutableStateFlow(false)

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))

        fun stop(context: Context) =
            context.stopService(Intent(context, RecordingService::class.java))
    }
}
```

- `LifecycleService`, from `lifecycle-service`, provides a `lifecycleScope`.
- After `startForegroundService` you have **a few seconds** to call `startForeground`. Miss it, and the app crashes. So do it first, before anything that might take time or return early.
- `onStartCommand` runs for *every* start, on the same instance. Without the check in `begin`, a second tap would start a second recording.
- `START_NOT_STICKY` says not to restart the service after the process was killed. With `START_STICKY` it comes back, with a `null` intent.

The `ACTION_STOP` branch above gets by without `startForeground` only because it's sent to a service that's already running.

---

## When you may start one

**Only from the foreground.** While the app is in the background, `startForegroundService` throws `ForegroundServiceStartNotAllowedException`. Exceptions include a tap on your notification or widget, an exact alarm, and a high-priority push message.

For `microphone`, `camera` and `location` it's stricter: even with an exception, these can't be started from the background, since their permissions hold only while the app is in use.

```kotlin
fun startRecording(context: Context): Boolean {
    val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
    if (allowed != PackageManager.PERMISSION_GRANTED) return false       // ask for it first, chapter 24
    return try {
        RecordingService.start(context)
        true
    } catch (e: ForegroundServiceStartNotAllowedException) {
        false                        // show a notification that the user can tap on instead
    }
}
```

Without the permission, it's the `startForeground` call *inside the service* that throws a `SecurityException`. A `try` around the start doesn't catch that, and the app crashes. So check before.

> ⚠️ **Gotcha:** `checkSelfPermission` says *granted* even in the background, and the start fails nevertheless with a `SecurityException`. Start such services from a visible activity.

---

## Time limits

`dataSync` and `mediaProcessing` may run six hours within 24 hours, for all services of the type together. Then the system calls `onTimeout`, and you have a few seconds to stop:

```kotlin
class ConvertService : LifecycleService() {
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()                   // otherwise the app crashes
    }
}
```

The count is reset when the user opens the app.

---

## Audio

For playback, use the `MediaSessionService` from Jetpack's *Media3*. It takes care of the notification, the controls on the lock screen, headphones and cars.

For apps that target API 37, the system enforces that sound in the background was intended by the user: playing, requesting audio focus and changing the volume need a foreground service, generally one that was started while the app was visible. Calls that don't qualify fail. <!-- API 37+ -->

---

## Bound services

For talking to a running service within the app, a shared `StateFlow` as above is enough, or an object in your container. A bound service with a `Binder` or AIDL interface is needed only when *another* app or process calls you. If you do, check who's calling, and protect the service with a permission.

---

## Stopping

Since Android 13, users can see and stop running foreground services in the notification shade. The app gets no callback: the whole process ends. Save what's necessary as you go along. <!-- API 33+ -->

---

## Rules of thumb

- Foreground services for what the user perceives as going on. Everything else is WorkManager.
- `startForeground` first, with a type.
- Start from a visible activity, and be ready for a refusal.
- State in a `StateFlow`, the UI observes it.
- A stop button in the notification.
- Expect the process to disappear at any time.
