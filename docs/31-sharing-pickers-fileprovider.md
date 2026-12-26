# 31 — Sharing, photo picker and FileProvider

*After this chapter you can exchange text, images and documents with other apps without asking for a single storage permission.*

---

## The principle

Apps can't read each other's files. They exchange **content URIs**, such as `content://com.example.notes.files/drafts/a.pdf`, along with a temporary permission for this one file. You get such URIs from the pickers, and you create them with a `FileProvider`.

---

## Sharing text

```kotlin
fun Context.shareText(text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
        .putExtra(Intent.EXTRA_TITLE, title)
    startActivity(Intent.createChooser(send, null))
}
```

`createChooser` always shows the share sheet, and copes with there being no app for it. Don't build one of your own.

---

## Sharing a file

Declare a provider, and say which folders it may serve:

```xml
<provider
    android:name="androidx.core.content.FileProvider"
    android:authorities="${applicationId}.files"
    android:exported="false"
    android:grantUriPermissions="true">
    <meta-data
        android:name="android.support.FILE_PROVIDER_PATHS"
        android:resource="@xml/file_paths" />
</provider>
```

```xml
<!-- res/xml/file_paths.xml -->
<paths>
    <cache-path name="shared" path="shared/" />
</paths>
```

```kotlin
suspend fun Context.shareAsFile(name: String, text: String) {
    val file = withContext(Dispatchers.IO) {
        File(cacheDir, "shared").apply { mkdirs() }.resolve(name).also { it.writeText(text) }
    }
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/markdown"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, null))
}
```

- **Share a copy** in a folder made for that, and never the whole of `filesDir`.
- **The flag and the clip data** give the permission to the receiver. So far the system has added it for `ACTION_SEND` by itself. From Android 18 on it won't, so be explicit. <!-- API 37+: announced -->
- A `file://` URI throws `FileUriExposedException`.

To check that it's set up properly, share something with your mail app and send it to yourself.

---

## Choosing photos

The photo picker shows the user's pictures, including those in the cloud. Your app only sees what was picked:

```kotlin
@Composable
fun PhotoButton(onPicked: (List<Uri>) -> Unit) {
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris -> if (uris.isNotEmpty()) onPicked(uris) }

    Button(
        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    ) { Text("Add photos") }
}
```

> ⚠️ **Gotcha:** Access to the URI ends when your app stops. If you store it in the database, it's worthless tomorrow. You can ask for lasting access, as with documents below, but the user may still delete the picture. If you need it, **copy the content** right away:

```kotlin
suspend fun Context.importToFiles(uri: Uri): File = withContext(Dispatchers.IO) {
    val dir = File(filesDir, "photos").apply { mkdirs() }
    val target = File(dir, "${java.util.UUID.randomUUID()}.jpg")
    val input = contentResolver.openInputStream(uri) ?: throw IOException("can't open $uri")
    input.use { from -> target.outputStream().use { to -> from.copyTo(to) } }
    target
}
```

Do this in `viewModelScope` rather than in the composable, so that a rotation doesn't cancel it. Give the file a name of your own. The one from outside could contain anything.

---

## Taking a photo

The camera app writes to a file that you provide:

```kotlin
@Composable
fun CameraButton(newPhotoUri: () -> Uri, onTaken: (Uri) -> Unit) {
    var target by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = target
        if (saved && uri != null) onTaken(uri)
    }
    Button(onClick = { newPhotoUri().let { target = it; camera.launch(it) } }) { Text("Take a photo") }
}
```

The URI comes from your `FileProvider`. `rememberSaveable` is essential here: camera apps need a lot of memory, and your process often doesn't survive the visit.

> ⚠️ **Gotcha:** If you declare the `CAMERA` permission in the manifest, for another feature, this intent requires it to be granted as well. If you don't declare it, none is needed.

---

## Documents

The system's file picker opens and creates files anywhere, including cloud storage:

```kotlin
@Composable
fun ExportButton(content: () -> String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val create = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) scope.launch { context.writeText(uri, content()) }
    }
    Button(onClick = { create.launch("notes.md") }) { Text("Export") }
}

suspend fun Context.writeText(uri: Uri, text: String) = withContext(Dispatchers.IO) {
    val out = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("can't write to $uri")
    out.use { it.write(text.encodeToByteArray()) }
}
```

`"wt"` means *write and truncate*. With `"w"`, some providers leave the rest of a longer old file at the end.

If you need a document again after a restart, ask for lasting access:

```kotlin
fun Context.keepAccess(uri: Uri) {
    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
```

That works for `OpenDocument` and `OpenDocumentTree`, and up to a certain number. The file can still be moved or deleted, so be prepared for it to fail.

To get the name and size of a document:

```kotlin
fun Context.displayName(uri: Uri): String? =
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
```

---

## Saving to the gallery

To put a picture where the gallery finds it, insert it through `MediaStore`. Your app needs no permission for files it has created itself:

```kotlin
suspend fun Context.saveToGallery(name: String, jpeg: ByteArray): Uri = withContext(Dispatchers.IO) {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Notes")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val uri = contentResolver.insert(collection, values) ?: throw IOException("can't create $name")
    contentResolver.openOutputStream(uri)?.use { it.write(jpeg) }
    contentResolver.update(uri, contentValuesOf(MediaStore.Images.Media.IS_PENDING to 0), null, null)
    uri
}
```

`IS_PENDING` hides it from others until it's complete.

---

## The clipboard

```kotlin
@Composable
fun CopyButton(text: String, secret: Boolean = false) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    TextButton(
        onClick = {
            scope.launch {
                val clip = ClipData.newPlainText("note", text)
                if (secret && Build.VERSION.SDK_INT >= 33) {
                    clip.description.extras = PersistableBundle().apply {
                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
                clipboard.setClipEntry(clip.toClipEntry())
            }
        },
    ) { Text("Copy") }
}
```

The system confirms copying by itself since Android 13, so don't add a message of your own. The flag for sensitive content keeps passwords out of its preview.

---

## Rules of thumb

- Pickers instead of permissions.
- Copy what was picked, at once, under a name of your own.
- `FileProvider` with a narrow folder, and explicit read permission.
- `rememberSaveable` for whatever the callback needs.
- `createChooser` for sharing.
- Treat content from other apps as untrusted: size, type and name may all be wrong.
