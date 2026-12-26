# 38 — R8, signing and release

*After this chapter you can build an optimised, signed release, understand why it crashes when the debug build doesn't, and publish it without unpleasant surprises.*

---

## R8

R8 processes the release build: it removes code and resources that nothing refers to, inlines, and shortens names. A Compose app often shrinks to a fraction of its size, and runs noticeably faster.

```kotlin
// app/build.gradle.kts
android {
    buildTypes {
        release {
            optimization { enable = true }
        }
    }
}
```

<!-- AGP 9.3+ -->
This includes code, resources and the default rules. In older projects you'll find `isMinifyEnabled = true`, `isShrinkResources = true` and a list of `proguardFiles`, which still works.

**Turn it on from the first day.** Adding it to a finished app means finding all problems at once.

---

## What breaks, and keep rules

R8 sees only direct references. What's found by *name at runtime* looks unused to it, and is removed or renamed:

- reflection and `Class.forName`
- classes that native code calls
- class or enum names that you've stored or sent to a server

Libraries bring rules for their own needs. Room, kotlinx.serialization, WorkManager and Compose work without any rules of yours. For your own reflection you write some, in a file with the ending `.keep` in `src/main/keepRules/`:

```
# app/src/main/keepRules/app.keep

# created by name from the configuration
-keep class com.example.notes.importers.** { <init>(); }

# called from JavaScript in a WebView
-keepclassmembers class com.example.notes.HelpBridge {
    @android.webkit.JavascriptInterface <methods>;
}
```

- **As narrow as possible.** `-keep class com.example.** { *; }` disables R8 for your whole app. You find it in many projects, as the first thing someone tried.
- **The constructor must be named.** `-keep class X` alone no longer keeps it. <!-- AGP 9.0+ -->
- Instead of a rule, consider a `when` or a map. Then R8 understands the reference.

### Finding the problem

The typical sign: `ClassNotFoundException`, `NoSuchMethodException`, or an empty object, only in the release build. In `app/build/outputs/mapping/release/`:

| File | Says |
|---|---|
| `mapping.txt` | old names and new ones |
| `usage.txt` | what was removed |
| `seeds.txt` | what was kept because of rules |

And in `configuration.txt` you find all rules together, including those of the libraries.

### Logs

To remove debug messages from the release:

```
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
```

---

## Reading stack traces

```
java.lang.IllegalStateException
    at a.b.c(r8-map-id-4f1c...:12)
```

With the matching mapping file you can translate it:

```sh
$ANDROID_HOME/cmdline-tools/latest/bin/retrace app/build/outputs/mapping/release/mapping.txt trace.txt
```

Google Play does it by itself, because the mapping is part of the bundle. **Archive the `mapping.txt` of every release** all the same. Without it, reports from the field can't be read, and it can't be produced afterwards.

---

## Signing

Android installs an update only if it's signed with the same key as the installed version. The key is your app's identity.

```sh
keytool -genkeypair -v -keystore upload.jks -alias upload \
    -keyalg RSA -keysize 4096 -validity 10000
```

Never put the keystore or its passwords into the repository. Read them from the environment, or from `~/.gradle/gradle.properties`:

```kotlin
// app/build.gradle.kts
val storePath = providers.environmentVariable("NOTES_KEYSTORE").orNull

android {
    signingConfigs {
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = System.getenv("NOTES_STORE_PASSWORD")
                keyAlias = "upload"
                keyPassword = System.getenv("NOTES_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }
}
```

With **Play App Signing**, Google holds the actual key, and yours is only for uploading. If you lose it, it can be replaced. If you distribute the app yourself and lose the key, you can never update it again. Keep two copies in different places.

> ⚠️ **Gotcha:** The app that users get from the store therefore carries a *different* signature than your local release build. App Links, Google sign-in and API keys with a fingerprint need the one from the Play console (chapter 25).

---

## Building

```sh
./gradlew bundleRelease       # app/build/outputs/bundle/release/app-release.aab, for Google Play
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk, to install directly
```

From a **bundle**, the store builds a small APK for each device: only its languages, density and processor.

`versionCode` must be higher with every upload. Derive it from the version or the build number, so that nobody forgets.

---

## Before you upload

Test the **release build**, and not only the debug build:

- [ ] Install it *over* the previous version, with data. Do the migrations run?
- [ ] Kill the process on every screen (chapter 07).
- [ ] Without a network, and with a bad one.
- [ ] Dark mode, 200 % text, a long language.
- [ ] In a small window and in a large one.
- [ ] Permissions refused.
- [ ] The oldest version that you support, and the newest.
- [ ] Look at the merged manifest: no surprising permissions, nothing exported by mistake.
- [ ] `lintRelease` without findings.

---

## Google Play

- **A recent `targetSdk`** is mandatory, and the requirement rises every year.
- **Data safety form**: what do you collect, and what do the libraries collect? You're answerable for both.
- **16 KB pages**: native libraries have to be built for them. Current versions of the common libraries are.
- **Tracks**: *internal testing* is available within minutes. New personal accounts must first run a closed test with a number of testers.
- **Staged rollout**: begin with a few per cent, watch the vitals for a day or two, then increase. You can halt a rollout, but not take back an installed version.

A mistake can only be repaired forwards: a new version with a higher `versionCode`. Something that you can switch off from your server saves you days.

### Outside the store

You can offer the APK for direct download, or through other stores such as F-Droid, which builds from source by itself. Users have to allow the installation from that source. Depending on country and device, Android may also require that the *developer* is registered with Google. Check the current state before you rely on that path.

---

## Automating

A pipeline for each push: `lintDebug testDebugUnitTest assembleRelease`. That the release build at least compiles with R8 is worth the minutes. For a tag, additionally: sign it with keys from the secret store, archive the mapping, upload.

---

## Rules of thumb

- R8 from the first day, and test what you ship.
- Narrow keep rules with a comment on why they exist.
- Archive the mapping of each release.
- Keys outside the repository, with a backup.
- Install over the old version before you publish.
- Staged rollout, always.
