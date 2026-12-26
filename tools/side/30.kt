import kotlinx.coroutines.channels.awaitClose
interface R1 { suspend fun scheduleAll() }
val Context.reminders: R1 get() = TODO()
suspend fun Context.showReminderFor(id: Long) {}
//!norun zzz
