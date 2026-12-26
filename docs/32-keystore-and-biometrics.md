# 32 — Keystore and biometrics

*After this chapter you can encrypt data with a key that never leaves the device, tie it to a fingerprint, and judge what that protects against.*

---

## What do you want to protect against?

Your app's files are already private: other apps can't read them, and the storage is encrypted while the phone is locked after a restart. A key of your own adds protection against somebody with a copy of the files, from a rooted device or a careless backup. Combined with biometrics, it protects against somebody holding the *unlocked* phone.

It doesn't protect against malware with root rights while your app has the data open. And for data that isn't sensitive it's only a source of errors.

---

## The Android Keystore

It creates and stores keys in secure hardware. Your app gets a *handle*: it can have data encrypted, but never sees the key.

```kotlin
class SecretBox(private val alias: String) {

    private val key: SecretKey by lazy { synchronized(lock) { loadOrCreate() } }

    private fun loadOrCreate(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as SecretKey?)?.let { return it }

        val spec = KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
            .setBlockModes(BLOCK_MODE_GCM)
            .setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.iv + cipher.doFinal(plain)
    }

    fun open(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    private companion object { val lock = Any() }      // shared by all instances
}
```

- **AES-GCM** encrypts, and notices any change to the data. The 12 bytes in front are the nonce. The Keystore creates a new one each time, and refuses one of yours.
- **`by lazy`** looks the key up once per `SecretBox`, so keep one instance in the container (chapter 20). What it holds is only a handle. The key itself never leaves the Keystore.
- **The lock** matters on first use. Without it, two threads could both find no key and create one each. The second replaces the first, and what was encrypted with the first is lost.
- Store the result in a file or a DataStore. To encrypt a whole DataStore, wrap its serializer.
- It's slow, some milliseconds per call, and blocks. Use `Dispatchers.Default`, and don't encrypt row by row. For large data, encrypt an ordinary AES key with it, and the data with that.

> ⚠️ **Gotcha:** The key is lost when the app is uninstalled, doesn't move to a new phone, and isn't in any backup. The encrypted file might be, though. So exclude the file from the backup (chapter 18), and be prepared for `open` to fail. The answer then is to sign in again, not to crash.

> **In older code** you'll find `EncryptedSharedPreferences` from `security-crypto`. That library is deprecated and has no direct successor. Use the Keystore with a DataStore, as above.

---

## Biometric confirmation

The library `androidx.biometric` shows the system's dialog. For Compose, use `biometric-compose`:

```toml
biometric-compose = { module = "androidx.biometric:biometric-compose", version = "1.4.0" }
```

```kotlin
@Composable
fun UnlockButton(onUnlocked: () -> Unit) {
    var message by remember { mutableStateOf<String?>(null) }

    val launcher = rememberAuthenticationLauncher { result ->
        when (result) {
            is AuthenticationResult.Success -> onUnlocked()
            is AuthenticationResult.Error -> message = result.errString.toString()
            is AuthenticationResult.CustomFallbackSelected -> Unit
        }
    }

    Column {
        Button(
            onClick = {
                launcher.launch(
                    biometricRequest("Unlock notes", AuthenticationRequest.Biometric.Fallback.DeviceCredential) {
                        setSubtitle("Private notes are locked")
                    },
                )
            },
        ) { Text("Unlock") }
        message?.let { Text(it) }
    }
}
```

`Fallback.DeviceCredential` allows the PIN or pattern instead. Without a fallback, people with a bandaged finger can't get in. Offer it, unless you have a reason not to.

Before you offer the setting at all, check that the device can do it:

```kotlin
fun Context.canUseBiometrics(): Boolean =
    BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
```

> **In older code** you'll see `BiometricPrompt` with a callback and an executor, which requires a `FragmentActivity`. The launcher above replaces it.

---

## Tying the key to the finger

The dialog alone is only an `if`. An attacker who can change the app's memory skips it. To make it mean something, let the *hardware* refuse to use the key without authentication:

```kotlin
fun lockedKeySpec(alias: String): KeyGenParameterSpec =
    KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
        .setBlockModes(BLOCK_MODE_GCM)
        .setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setUserAuthenticationRequired(true)
        .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        .setInvalidatedByBiometricEnrollment(true)
        .build()

fun decryptRequest(cipher: Cipher): AuthenticationRequest =
    biometricRequest("Unlock notes") {
        setMinStrength(AuthenticationRequest.Biometric.Strength.Class3(BiometricPrompt.CryptoObject(cipher)))
    }
```

The sequence: initialise the cipher with the key, put it into the request, and after success call `doFinal` on the cipher from the result, `result.crypto?.cipher`. A `0` for the time means that each use needs a new confirmation.

- **Class 3**, or *strong*, is required for this. Some face unlocks are only Class 2.
- If the user adds a fingerprint, the key becomes invalid, and `init` throws `KeyPermanentlyInvalidatedException`. Delete the key, create a new one, and let the user sign in again.

So data under such a key must be recoverable in another way: from the server, or with a password.

---

## Signing in

For accounts there's Jetpack's **Credential Manager**: passkeys, saved passwords and "Sign in with Google" in one dialog. A passkey is a key pair in the Keystore for your website, and replaces the password altogether. If you're building a login today, start there. You need a server that speaks WebAuthn.

Store the session token that you get encrypted, with `SecretBox`.

---

## More protection for the screen

```kotlin
@Composable
fun SecureScreen(content: @Composable () -> Unit) {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val users = window?.let { secureUsers.merge(it, 1, Int::plus) }
        if (users == 1) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (window != null && secureUsers.merge(window, -1) { a, b -> (a + b).takeIf { it > 0 } } == null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
    content()
}

private val secureUsers = java.util.WeakHashMap<Window, Int>()      // main thread only
```

The flag belongs to the window, not to the screen. During a transition two screens are shown at once, and the one that leaves must not clear the flag for the one that arrives. That's why the users are counted.

`FLAG_SECURE` prevents screenshots, recordings and the preview in the recents list. Use it for passwords and payment data. On everything else it only annoys people.

---

## Rules of thumb

- Decide what you're protecting against before you encrypt.
- AES-GCM with a key from the Keystore, and no crypto of your own.
- Expect every key to be lost one day.
- Exclude encrypted files from backups.
- Without a `CryptoObject`, a biometric dialog is a courtesy, not a lock.
- Always a fallback for the user, never one for the attacker.
