# 27 — WorkManager

*After this chapter you can hand work to the system that gets done even if the app is closed, the network is down, or the phone restarts.*

---

## When to use it

For work that **must be finished**, but not this very second: uploading what was written offline, a nightly sync, cleaning up. WorkManager stores the request in a database, waits for the conditions you name, and tries again after a failure.

| Work | Use |
|---|---|
| belongs to a screen | `viewModelScope` (chapter 15) |
| must be finished, any time soon | **WorkManager** |
| the user watches or hears it going on | a foreground service (chapter 28) |
| has to happen at exactly 7:00 | an alarm (chapter 30) |

```toml
work-runtime = { module = "androidx.work:work-runtime", version = "2.12.0" }
work-testing = { module = "androidx.work:work-testing", version = "2.12.0" }
```

---

## A worker

```kotlin
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val noteId = inputData.getLong(KEY_NOTE_ID, -1)
        if (noteId < 0) return Result.failure()

        return try {
            applicationContext.uploader.upload(noteId)
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < 5) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val KEY_NOTE_ID = "note_id"

        fun enqueue(context: Context, noteId: Long) {
            val request = OneTimeWorkRequestBuilder<UploadWorker>()
                .setInputData(workDataOf(KEY_NOTE_ID to noteId))
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, java.time.Duration.ofSeconds(30))
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork("upload-$noteId", ExistingWorkPolicy.REPLACE, request)
        }
    }
}
```

- **`success`**, **`failure`** and **`retry`** are the possible results. `retry` runs it again after a pause, which grows each time.
- **Input data** is limited to 10 KB. Pass IDs, and let the worker load the rest.
- **`applicationContext.uploader`** comes from your container (chapter 20). The system creates the worker, so there's no constructor for your dependencies.

> ⚠️ **Gotcha:** A worker can run **twice**. If the process dies after the upload but before the result has been recorded, it starts over. So the server has to recognise repeated requests, for example by an ID that you generate on the device.

> ⚠️ **Gotcha:** An uncaught exception counts as `failure`, not as `retry`. The work is over, silently. Catch what may go away by itself.

---

## Unique work

Without a name, each `enqueue` adds another request. With one, you decide what happens if there already is one:

| Policy | Existing work |
|---|---|
| `KEEP` | goes on, the new request is dropped |
| `REPLACE` | is cancelled |
| `APPEND_OR_REPLACE` | the new one runs after it |

`KEEP` for "sync everything", `REPLACE` for "upload the latest version of this".

---

## Conditions

```kotlin
val whenConvenient = Constraints(
    requiredNetworkType = NetworkType.UNMETERED,
    requiresCharging = true,
    requiresBatteryNotLow = true,
)
```

If a condition no longer holds while the worker is running, it's **stopped**: the coroutine is cancelled, and the work runs again later. That's one more reason why each step should be repeatable.

---

## Periodic work

```kotlin
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}

fun scheduleSync(context: Context) {
    val request = PeriodicWorkRequestBuilder<SyncWorker>(java.time.Duration.ofHours(6))
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .build()

    WorkManager.getInstance(context)
        .enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.UPDATE, request)
}
```

- The shortest interval is 15 minutes.
- It runs once in each interval, at *some* point. There's no time of day.
- `UPDATE` applies changed settings without starting the interval over. It makes calling `scheduleSync` at every start harmless.

---

## When does it run?

The system collects work, to wake up the device less often. How long yours has to wait depends on:

- **Doze**: the phone lies still and dark. Work runs in short maintenance windows, which get rarer.
- **App standby buckets**: the less often your app is used, the less it may do. An app that's seldom opened gets a few runs a day.
- **Force stop**: nothing runs until the user opens the app again.
- **The manufacturer.** Some are stricter than Android demands.

So never promise the user a time that depends on it.

If the user has just triggered something and waits for it, such as sending a message, ask for priority:

```kotlin
fun sendNow(context: Context, id: Long) {
    val request = OneTimeWorkRequestBuilder<UploadWorker>()
        .setInputData(workDataOf("note_id" to id))
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .build()
    WorkManager.getInstance(context).enqueue(request)
}
```

There's a quota for it. When it's used up, the policy above lets it run as ordinary work.

An ordinary worker has to finish within ten minutes. For longer ones, split the work up, or make it a foreground service with `setForeground(...)`, under the rules of chapter 28.

---

## Chains

```kotlin
fun exportAll(context: Context, prepare: OneTimeWorkRequest, parts: List<OneTimeWorkRequest>, finish: OneTimeWorkRequest) {
    WorkManager.getInstance(context)
        .beginUniqueWork("export", ExistingWorkPolicy.KEEP, prepare)
        .then(parts)              // in parallel
        .then(finish)             // when all have succeeded
        .enqueue()
}
```

The output of one step is part of the input of the next. If one fails, the rest is cancelled. Before you build a chain, consider whether one worker with three function calls would do.

---

## Showing progress

```kotlin
@Composable
fun UploadStatus(noteId: Long) {
    val context = LocalContext.current
    val info by remember(noteId) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("upload-$noteId")
    }.collectAsStateWithLifecycle(emptyList())

    when (info.lastOrNull()?.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Text("Waiting for a connection")
        WorkInfo.State.RUNNING -> Text("Uploading")
        WorkInfo.State.FAILED -> Text("Upload failed")
        else -> Unit
    }
}
```

The better design is often a column `uploaded` in the database, which the worker sets and the UI watches anyway.

---

## Testing

A single worker runs in a local test, without waiting for conditions:

```kotlin
suspend fun runUpload(context: Context, id: Long): ListenableWorker.Result =
    TestListenableWorkerBuilder<UploadWorker>(context, inputData = workDataOf("note_id" to id))
        .build()
        .doWork()
```

On a device:

```sh
adb shell dumpsys jobscheduler | grep -A20 com.example.notes     # what's waiting, and for what
adb shell cmd jobscheduler run -f com.example.notes <job-id>     # run it now
adb shell dumpsys deviceidle force-idle                          # simulate Doze, "unforce" to end
adb shell am set-standby-bucket com.example.notes rare
```

---

## Rules of thumb

- WorkManager for whatever must be finished, and only for that.
- Repeatable steps: a worker may run twice or be interrupted.
- Always a unique name with a policy.
- IDs as input, state in the database.
- `retry` for what passes, `failure` for what doesn't.
- No promises about the time.
