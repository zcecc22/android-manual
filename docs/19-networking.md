# 19 — Networking

*After this chapter you can call a JSON API with nothing but the platform and kotlinx.serialization, handle the ways it fails, and keep the app useful without a connection.*

---

## Permission and policy

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

This permission is granted at installation, and nobody is asked. What else applies:

- **HTTPS only.** Unencrypted requests are blocked by default. To allow them for a development server, use a network security configuration, and only in the debug build:

  ```xml
  <!-- src/debug/res/xml/network_security_config.xml -->
  <network-security-config>
      <domain-config cleartextTrafficPermitted="true">
          <domain includeSubdomains="false">10.0.2.2</domain>
      </domain-config>
  </network-security-config>
  ```

  Refer to it with `android:networkSecurityConfig` on the `application` element. `10.0.2.2` is your computer as seen from the emulator.

- **Devices on the local network need a permission.** For apps that target API 37, connecting to a printer, a NAS or a server at home requires `ACCESS_LOCAL_NETWORK`, which the user has to grant (chapter 24). It applies to all sockets, whatever library you use. For finding a single device, `NsdManager` has a system dialog that works without it. <!-- API 37+ -->

---

## A client by hand

`HttpURLConnection` is old and clumsy, but it's always there, and forty lines hide it:

```kotlin
class HttpException(val status: Int, message: String) : IOException("HTTP $status: $message")

class Http(
    private val baseUrl: String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val token: suspend () -> String? = { null },
) {
    suspend fun request(method: String, path: String, body: String? = null): String {
        val auth = token()
        return withContext(io) {
            val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
            val closer = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { connection.disconnect() }
            }
            try {
                connection.requestMethod = method
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("Accept", "application/json")
                if (auth != null) connection.setRequestProperty("Authorization", "Bearer $auth")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.encodeToByteArray()) }
                }
                val status = connection.responseCode
                if (status !in 200..299) {
                    val detail = connection.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
                    throw HttpException(status, detail.take(200))
                }
                connection.inputStream.use { it.readBytes().decodeToString() }
            } catch (e: IOException) {
                ensureActive()               // cancelled: report that, not the broken connection
                throw e
            } finally {
                closer.cancel()
            }
        }
    }
}
```

The details matter:

- **Both timeouts.** The default is to wait for ever.
- **`errorStream`** holds the body for a status of 400 and up. `inputStream` throws in that case.
- **Cancelling** doesn't interrupt a blocking read. So a second coroutine waits for the cancellation, and closes the connection when it comes. That makes the read fail, and `ensureActive` turns the failure into a proper cancellation.

---

## An API on top

```kotlin
@Serializable
data class NoteDto(
    val id: Long,
    val title: String,
    @SerialName("updated_at") val updatedAt: String? = null,
)

class NotesApi(private val http: Http) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    suspend fun list(): List<NoteDto> = json.decodeFromString(http.request("GET", "/notes"))

    suspend fun create(title: String): NoteDto =
        json.decodeFromString(http.request("POST", "/notes", json.encodeToString(NoteDto(0, title))))
}
```

`ignoreUnknownKeys` is essential. Otherwise, the first field that the server adds breaks every installed version of the app. Give all properties that might be missing a default.

Keep the DTOs to this file, and convert them to your own types in the repository.

---

## Failure is normal

On a phone, requests fail all the time: a tunnel, a lift, a hotel's login page. Distinguish what the user can do about it:

```kotlin
sealed interface LoadError {
    data object Offline : LoadError
    data object SignedOut : LoadError
    data class Server(val status: Int) : LoadError
}

fun Exception.toLoadError(): LoadError = when (this) {
    is HttpException -> if (status == 401) LoadError.SignedOut else LoadError.Server(status)
    is IOException, is SerializationException -> LoadError.Offline
    else -> throw this
}

HttpException(401, "").toLoadError()       // => SignedOut
HttpException(503, "").toLoadError()       // => Server(status=503)
IOException("reset").toLoadError()         // => Offline
```

(A `SerializationException` counts as offline, because it's typically the HTML of a captive portal.)

Retry only what's safe to repeat, with growing pauses:

```kotlin
suspend fun <T> retrying(times: Int = 3, first: kotlin.time.Duration = 500.milliseconds, block: suspend () -> T): T {
    var pause = first
    repeat(times - 1) {
        try {
            return block()
        } catch (e: IOException) {
            if (e is HttpException && e.status < 500) throw e
            delay(pause)
            pause *= 2
        }
    }
    return block()
}
```

Don't check for a connection first. The answer may be wrong a moment later, and you have to handle the failure anyway. Just try.

---

## Offline first

The most effective way to deal with the network is not to show its results directly. **The UI reads the database, and the network writes to it:**

```kotlin
interface NoteStore {
    fun observeAll(): Flow<List<NoteDto>>
    suspend fun replaceAll(notes: List<NoteDto>)
}

class SyncedNotes(private val store: NoteStore, private val api: NotesApi) {
    val notes: Flow<List<NoteDto>> = store.observeAll()

    suspend fun refresh() = store.replaceAll(api.list())
}
```

- The screen has something to show immediately, always.
- `refresh` can fail without anything disappearing. A small message is enough.
- There's one source of truth. Two screens can't contradict each other.

For changes made while offline, write them to the database with a flag, and let WorkManager upload them (chapter 27).

---

## Images

Download, decode on a background thread, and *scale while decoding*. A photo from a phone has fifty megapixels, which is 200 MB as a bitmap:

```kotlin
suspend fun decodeScaled(file: File, maxSize: Int): Bitmap = withContext(Dispatchers.IO) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val largest = maxOf(info.size.width, info.size.height)
        if (largest > maxSize) {
            val scale = maxSize.toFloat() / largest
            decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
        }
    }
}
```

Add a cache in memory (`LruCache`), one on disk, cancelling while scrolling, and placeholders, and you have rebuilt **Coil**. For an app with more than a few pictures, use it.

---

## When to use a library

The client above does requests with JSON. It doesn't do multipart uploads, WebSockets, certificate pinning per call, or logging and authentication as reusable steps. **OkHttp** does, **Retrofit** generates the API class from an interface, and **Ktor** does both in pure Kotlin. Nearly all large apps use one of them, for good reasons. You now know what's underneath.

> ⚠️ **Gotcha:** Whatever you put into the app can be read by anybody who has it: API keys, secrets, URLs. R8 only makes it a little harder. A key that costs money belongs on your server.

---

## Rules of thumb

- Timeouts on every request, and cancellation that really closes the connection.
- `ignoreUnknownKeys = true`, defaults for whatever may be missing.
- Show from the database, refresh from the network.
- Try and handle the failure, don't check for a connection first.
- Retry only idempotent requests, with increasing pauses.
- No secrets in the app.
