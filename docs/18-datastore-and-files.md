# 18 — DataStore and files

*After this chapter you can store settings and files in the right place, read them safely, and control what ends up in a backup.*

---

## What goes where

| Data | Store |
|---|---|
| Structured, searchable, growing | Room (chapter 17) |
| Settings, small values | DataStore |
| Documents and images of your app | files in `filesDir` |
| Things that can be downloaded again | files in `cacheDir` |
| Files that belong to the user | the system's file picker (chapter 31) |
| Secrets | encrypted with a key from the Keystore (chapter 32) |

---

## Preferences DataStore

For a few independent values:

```kotlin
val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val store: DataStore<Preferences>) {
    private object Keys {
        val DARK = booleanPreferencesKey("dark_mode")
        val SORT = stringPreferencesKey("sort_order")
    }

    val darkMode: Flow<Boolean> = store.data.map { it[Keys.DARK] ?: false }

    suspend fun setDarkMode(on: Boolean) {
        store.edit { it[Keys.DARK] = on }
    }
}

val settings = SettingsRepository(context.settingsStore)
settings.setDarkMode(true)
settings.darkMode.first()          // => true
```

- **Reading is a `Flow`.** The UI is updated when a value changes, from wherever.
- **Writing is a transaction.** `edit` reads, changes and writes atomically.
- Both are safe on the main thread.

> ⚠️ **Gotcha:** There must be only **one** DataStore per file in a process. A second one throws `IllegalStateException: There are multiple DataStores active for the same file`. So declare the delegate at the top level of a file, never in a class.

> **In older code:** `SharedPreferences` reads the file on the thread that asks, and hides write errors. To take over its values, pass `produceMigrations = { listOf(SharedPreferencesMigration(it, "old_name")) }` to the delegate.

---

## Typed DataStore

When settings belong together, use your own type. With kotlinx.serialization it takes one small class:

```kotlin
@Serializable
data class UserSettings(
    val darkMode: Boolean = false,
    val sortOrder: String = "newest",
    val fontScale: Float = 1f,
)

object UserSettingsSerializer : Serializer<UserSettings> {
    private val json = Json { ignoreUnknownKeys = true }

    override val defaultValue = UserSettings()

    override suspend fun readFrom(input: InputStream): UserSettings =
        try {
            json.decodeFromString<UserSettings>(input.readBytes().decodeToString())
        } catch (e: SerializationException) {
            throw CorruptionException("can't read the settings", e)
        }

    override suspend fun writeTo(t: UserSettings, output: OutputStream) {
        output.write(json.encodeToString(t).encodeToByteArray())
    }
}

val Context.userSettings: DataStore<UserSettings> by dataStore(
    fileName = "user_settings.json",
    serializer = UserSettingsSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { UserSettings() },
)

context.userSettings.updateData { it.copy(sortOrder = "title") }
context.userSettings.data.first()
// => UserSettings(darkMode=false, sortOrder=title, fontScale=1.0)
```

Prefer this one as soon as there are more than three or four values. No keys, no casts, and defaults in one place.

- `ignoreUnknownKeys` and default values let an old file be read by a new version, and the other way round.
- The **corruption handler** starts over with the defaults if the file is damaged. Without one, every read throws.

DataStore always reads and writes the whole file. It's for kilobytes. For lists that grow, use Room.

---

## Files

Two folders belong to your app alone. No permission is needed, and both are deleted when it's uninstalled:

```kotlin
class DraftFiles(context: Context) {
    private val dir = File(context.filesDir, "drafts").apply { mkdirs() }

    suspend fun write(name: String, text: String) = withContext(Dispatchers.IO) {
        val target = AtomicFile(File(dir, name))
        val out = target.startWrite()
        try {
            out.write(text.encodeToByteArray())
            target.finishWrite(out)
        } catch (e: IOException) {
            target.failWrite(out)
            throw e
        }
    }

    suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
        try {
            AtomicFile(File(dir, name)).readFully().decodeToString()
        } catch (e: FileNotFoundException) {
            null
        }
    }
}

val drafts = DraftFiles(context)
drafts.write("a.txt", "hello")
drafts.read("a.txt")               // => "hello"
drafts.read("b.txt")               // => null
```

- **`filesDir`** is permanent.
- **`cacheDir`** may be emptied by the system at any time, when space runs out. It's still up to you to keep it from growing.
- **`AtomicFile`** leaves the old content intact if the process dies in the middle of writing. With `writeText`, you'd be left with half a file.

File operations block, so wrap them in `withContext(Dispatchers.IO)`.

> ⚠️ **Gotcha:** Don't store absolute paths. They can change, for example when a backup is restored on another device or under a different user. Store the name, and build the path from `filesDir`.

`getExternalFilesDir()` also belongs to your app, but is on shared storage, where a computer connected by cable can see it. It's for large files that users might want to get at. You can't rely on it being private.

---

## Files of the user

You can't just write to *Documents* or read all the photos. Since Android 11, each app sees its own files only. For everything else, ask the user through a system dialog, which needs no permission either: the photo picker, or the document picker. Both are in chapter 31.

---

## Backup

By default, the system backs up your files, databases and DataStores to the user's Google account, up to 25 MB, and copies them to a new device. Decide what should be included:

```xml
<!-- res/xml/data_extraction_rules.xml -->
<data-extraction-rules>
    <cloud-backup disableIfNoEncryptionCapabilities="true">
        <exclude domain="file" path="keys/" />
        <exclude domain="database" path="cache.db" />
    </cloud-backup>
    <device-transfer>
        <exclude domain="file" path="keys/" />
    </device-transfer>
</data-extraction-rules>
```

```xml
<application android:dataExtractionRules="@xml/data_extraction_rules" />
```

- **Exclude anything encrypted with the Keystore.** Its keys never leave the device, so the restored data can't be read.
- **Exclude tokens and IDs of the device.**
- `cacheDir` and `noBackupFilesDir` are never included.

> ⚠️ **Gotcha:** Test the restore, not just the backup. An app that starts for the first time *with* data, from an older version, is a case that nobody thinks of.

---

## Space

Ask before downloading something large:

```kotlin
suspend fun Context.hasRoomFor(bytes: Long): Boolean = withContext(Dispatchers.IO) {
    val storage = getSystemService<StorageManager>()!!
    storage.getAllocatableBytes(storage.getUuidForPath(filesDir)) >= bytes
}
```

---

## Rules of thumb

- Room for data, DataStore for settings, files for blobs.
- A typed DataStore with a corruption handler, declared once at the top level.
- `AtomicFile` for anything you'd miss.
- `cacheDir` for whatever can be fetched again.
- Names, not absolute paths.
- Write backup rules before the first release, and try a restore.
