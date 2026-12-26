# 30 — Broadcasts and alarms

*After this chapter you can react to events of the system, and have something happen at a certain time, as precisely as the user really needs it.*

---

## Broadcasts

A broadcast is an intent that goes to everyone interested. The receiver gets it in `onReceive`, on the main thread.

**Registered at runtime** it lives as long as the component:

```kotlin
fun Context.timeZoneChanges(): Flow<String> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(java.util.TimeZone.getDefault().id)
        }
    }
    ContextCompat.registerReceiver(
        this@timeZoneChanges, receiver, IntentFilter(Intent.ACTION_TIMEZONE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    awaitClose { unregisterReceiver(receiver) }
}
```

You have to say whether other apps may send to it. `RECEIVER_NOT_EXPORTED` still receives the system's broadcasts, so it's nearly always right.

**Declared in the manifest** it works even if the app isn't running. The system starts the process for it. Only a few broadcasts are allowed there, the most important being `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `LOCALE_CHANGED` and `TIMEZONE_CHANGED`. Things like "network has changed" or "the screen was turned on" are not among them.

```xml
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />

<receiver android:name=".BootReceiver" android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.BOOT_COMPLETED" />
        <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
    </intent-filter>
</receiver>
```

Within your own app you need no broadcasts at all. A `SharedFlow` or the database does the same job, with types.

---

## Work in a receiver

`onReceive` has to return quickly. When it does, the process counts as unused and may be killed, along with any coroutine that you've just started. For a few seconds of work there's `goAsync()`:

```kotlin
fun BroadcastReceiver.launchAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        launchAsync { context.reminders.scheduleAll() }
    }
}
```

There are about ten seconds, then an ANR. For anything longer, start a worker (chapter 27).

> ⚠️ **Gotcha:** Check `intent.action`. An exported receiver can be called by any app, with any intent.

---

## Alarms

`AlarmManager` sends an intent at a point in time, even if the app isn't running. First decide how exact it has to be:

| Need | Call | Permission |
|---|---|---|
| "around that time" | `setAndAllowWhileIdle`, `setWindow` | none |
| to the minute | `setExactAndAllowWhileIdle` | yes |
| an alarm clock | `setAlarmClock` | yes |
| every day, roughly | WorkManager | none |

**Inexact is the default.** It may come up to an hour late, and later in Doze. That's enough for "you haven't written anything today".

**Exact** alarms cost battery and are restricted. There are two permissions:

- **`USE_EXACT_ALARM`** is granted at installation, but the store admits it only for alarm clocks and calendars.
- **`SCHEDULE_EXACT_ALARM`** has to be switched on by the user in the settings. On Android 14 and later it's off for newly installed apps. <!-- API 34+ -->

---

## A reminder

The permission and the receiver have to be in the manifest. Without the first, `canScheduleExactAlarms()` is always `false`. Without the second, the alarm goes off and nothing happens, with no error:

```xml
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />

<application>
    <receiver android:name=".ReminderReceiver" android:exported="false" />
</application>
```

```kotlin
class ReminderScheduler(private val context: Context) {
    private val alarms = context.getSystemService<AlarmManager>()!!

    fun schedule(noteId: Long, at: java.time.Instant) {
        val pending = pendingIntent(noteId)
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending)
        }
    }

    fun cancel(noteId: Long) = alarms.cancel(pendingIntent(noteId))

    private fun pendingIntent(noteId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        noteId.toInt(),
        Intent(context, ReminderReceiver::class.java).setData("note:$noteId".toUri()),
        PendingIntent.FLAG_IMMUTABLE,
    )
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart?.toLongOrNull() ?: return
        launchAsync { context.showReminderFor(id) }
    }
}
```

It falls back to the inexact version when the permission is missing. To let the user grant it, open `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM`, and explain before why. When they do, the system sends the broadcast `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`, and you can set the alarms again.

- **`RTC_WAKEUP`** goes by the clock on the wall and wakes the device. **`ELAPSED_REALTIME_WAKEUP`** counts from boot, for "in 20 minutes", and doesn't care if the clock is changed.
- To cancel, you need an equal pending intent: same class, data and request code.

---

## What erases your alarms

- **A restart of the phone.**
- **Force stop.**
- **Withdrawing the permission** for exact alarms.

And an update of the app may do the same. So the database is the truth, and alarms are derived from it. A function `scheduleAll()` reads all future reminders and sets them again: after `BOOT_COMPLETED`, after `MY_PACKAGE_REPLACED`, and at the start of the app.

> ⚠️ **Gotcha:** "Every day at 8:00" isn't "every 24 hours". When the clocks change or the user travels, a fixed interval is off. Compute the next occurrence with `java.time` in the current time zone, set *one* alarm, and set the next one when it goes off. React to `TIMEZONE_CHANGED` as well.

```kotlin
import java.time.*

fun nextOccurrence(time: LocalTime, now: ZonedDateTime): ZonedDateTime {
    val today = now.with(time)
    return if (today.isAfter(now)) today else now.plusDays(1).with(time)
}

val paris = ZoneId.of("Europe/Paris")
val evening = ZonedDateTime.of(2026, 3, 28, 20, 0, 0, 0, paris)      // the clocks change that night
nextOccurrence(LocalTime.of(8, 0), evening)
// => 2026-03-29T08:00+02:00[Europe/Paris]
```

---

## Testing

```sh
adb shell dumpsys alarm | grep -A5 com.example.notes
adb shell dumpsys deviceidle force-idle
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p com.example.notes      # emulator or root only
```

And once with a real restart of the phone.

---

## Rules of thumb

- Flows within the app, broadcasts only with the outside.
- `RECEIVER_NOT_EXPORTED`, unless another app sends.
- `goAsync` for seconds, a worker for minutes.
- Inexact alarms, unless a user would complain about ten minutes.
- The database knows all reminders, and `scheduleAll()` restores the alarms.
- Dates with `java.time`, never in multiples of 24 hours.
