# 29 — Notifications

*After this chapter you can show notifications that arrive, open the right screen, and are useful enough that people leave them on.*

---

## Three prerequisites

A notification needs a **permission**, a **channel**, and a **small icon**. If one of the first two is missing, nothing happens, and no error is reported.

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```

This is a runtime permission since Android 13 (chapter 24). Ask when the user turns on a reminder, not at the first start. <!-- API 33+ -->

---

## Channels

A channel is a category that the user can turn off or make silent separately. Create them at the start. Doing it again is harmless:

```kotlin
object Channels {
    const val REMINDERS = "reminders"
    const val SYNC = "sync"

    fun create(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(REMINDERS, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName("Reminders")
                    .setDescription("When a note is due")
                    .build(),
                NotificationChannelCompat.Builder(SYNC, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("Synchronisation")
                    .build(),
            ),
        )
    }
}
```

| Importance | Behaviour |
|---|---|
| `HIGH` | makes a sound and appears on top of the screen |
| `DEFAULT` | makes a sound |
| `LOW` | silent |
| `MIN` | silent, and collapsed |

> ⚠️ **Gotcha:** Once created, a channel belongs to the user. Your code can't raise its importance any more. Even deleting and recreating it brings back the old settings. If you got it wrong, you need a channel with a new ID.

---

## Showing one

```kotlin
fun showReminder(context: Context, noteId: Long, title: String) {
    val open = PendingIntent.getActivity(
        context,
        noteId.toInt(),
        Intent(Intent.ACTION_VIEW, "https://notes.example.com/note/$noteId".toUri())
            .setClass(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    val notification = NotificationCompat.Builder(context, Channels.REMINDERS)
        .setSmallIcon(R.drawable.ic_note)
        .setContentTitle(title)
        .setContentText("Due now")
        .setContentIntent(open)
        .setAutoCancel(true)
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .build()

    val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
    if (allowed == PackageManager.PERMISSION_GRANTED) {
        NotificationManagerCompat.from(context).notify("reminder", noteId.toInt(), notification)
    }
}
```

- **The icon** must be a single-colour shape on a transparent background. A coloured one shows up as a grey square.
- **Tag and ID** identify it. The same pair replaces an existing notification, silently if you add `setOnlyAlertOnce(true)`. `cancel(tag, id)` removes it.
- **`setAutoCancel`** removes it when it's tapped.
- **The check** through `ContextCompat` also works before Android 13, where it reports whether notifications are turned on for the app.
- **`VISIBILITY_PRIVATE`** hides the content on the lock screen, if the user wants that.

---

## Pending intents

A `PendingIntent` is a permission slip: whoever holds it can start your intent, *in your name*.

- **`FLAG_IMMUTABLE`**, always, unless something has to be filled in, as with a direct reply.
- **An explicit target**: `setClass`. Otherwise, somebody else could intercept it.

> ⚠️ **Gotcha:** Two pending intents count as the same if action, data, class and request code match. **Extras aren't compared.** If you put the note's ID only in an extra, all notifications open the same note. Use a different request code or, as above, a different URI for each.

The activity turns the URI into a destination, with the function from chapter 25.

---

## Actions

Up to three buttons. If no UI is needed, send them to a receiver:

```kotlin
class DoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                context.markDone(id)
                NotificationManagerCompat.from(context).cancel("reminder", id.toInt())
            } finally {
                pending.finish()
            }
        }
    }
}

fun doneAction(context: Context, id: Long): NotificationCompat.Action {
    val intent = Intent(context, DoneReceiver::class.java).putExtra("id", id)
    val pending = PendingIntent.getBroadcast(context, id.toInt(), intent, PendingIntent.FLAG_IMMUTABLE)
    return NotificationCompat.Action.Builder(0, "Done", pending).build()
}
```

It has to be declared as well: `<receiver android:name=".DoneReceiver" android:exported="false" />`.

`goAsync()` keeps the receiver alive after `onReceive` has returned, for up to ten seconds (chapter 30).

A receiver must not start an activity from a notification. If the action opens a screen, use `PendingIntent.getActivity` straight away.

---

## More content

```kotlin
fun styled(context: Context, text: String, lines: List<String>): List<NotificationCompat.Builder> {
    fun builder() = NotificationCompat.Builder(context, Channels.REMINDERS).setSmallIcon(R.drawable.ic_note)
    return listOf(
        builder().setStyle(NotificationCompat.BigTextStyle().bigText(text)),
        builder().setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }),
    )
}
```

For messengers there's `MessagingStyle`, together with `RemoteInput` for replying directly.

For something that's in progress, such as an upload:

```kotlin
fun uploading(context: Context, percent: Int): Notification =
    NotificationCompat.Builder(context, Channels.SYNC)
        .setSmallIcon(R.drawable.ic_note)
        .setContentTitle("Uploading")
        .setProgress(100, percent, false)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .build()
```

Update it a few times per second at most. The system drops the rest.

**Live updates** are for activities with a clear beginning and end that the user follows, such as a delivery or navigation. They stay visible at the top and on the lock screen. They use `NotificationCompat.ProgressStyle` and `setRequestPromotedOngoing(true)`, plus the permission `POST_PROMOTED_NOTIFICATIONS`. <!-- API 36+ -->

---

## Groups

If several arrive, group them with `setGroup("notes")`, and add a summary notification with `setGroupSummary(true)`. Better still, write one that says "4 notes are due".

---

## Push messages

A message from a server arrives through **Firebase Cloud Messaging**, Google's service, outside the scope of this manual. What's in this chapter applies to it all the same, since your code shows the notification in the end. Without Google's services, all that's left is to ask regularly with WorkManager.

---

## Testing

```sh
adb shell dumpsys notification --noredact | grep -A15 com.example.notes
adb shell cmd notification post -t "Title" tag "Text"
```

Check with the permission revoked, with the channel turned off, and on the lock screen.

---

## Rules of thumb

- One channel for each kind of message that somebody might want to turn off.
- Choose the importance carefully. You get one try.
- `FLAG_IMMUTABLE`, an explicit target, and a distinct URI or request code.
- Tag and ID, so that updates replace instead of adding up.
- Each notification opens the thing it's about.
- When in doubt, don't send it.
