# 06 — Project, Gradle and manifest

*After this chapter you can read and write every file of an Android project's build, add a dependency or a plugin, and know what belongs in the manifest.*

---

## Layout

```
notes/
├── settings.gradle.kts            which modules, which repositories
├── build.gradle.kts               plugin versions for all modules
├── gradle.properties              switches and memory
├── gradle/
│   ├── libs.versions.toml         the version catalog
│   └── wrapper/                   pins Gradle itself
├── gradlew
└── app/
    ├── build.gradle.kts           the app's build file
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── kotlin/            code
        │   ├── res/               resources (chapter 14)
        │   └── keepRules/         rules for R8 (chapter 38)
        ├── test/kotlin/           tests on your computer
        └── androidTest/kotlin/    tests on a device
```

Commit everything except `build/`, `.gradle/` and `local.properties`, which holds the path to your SDK.

---

## The version catalog

`gradle/libs.versions.toml` holds all versions in one place:

```toml
[versions]
agp = "9.5.3"
kotlin = "2.5.0"
ksp = "2.3.16"
composeBom = "2026.12.00"
activity = "1.13.1"
lifecycle = "2.11.1"

[libraries]
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
compose-material3 = { module = "androidx.compose.material3:material3" }
compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activity" }
lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

In build files, `compose-material3` becomes `libs.compose.material3`.

The Compose libraries have no version. The **BOM** (*bill of materials*) lists versions that work together, and you only choose the BOM.

---

## The build files

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories { google(); mavenCentral() }
}
rootProject.name = "Notes"
include(":app")
```

```kotlin
// build.gradle.kts
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
```

```kotlin
// app/build.gradle.kts
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.notes"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.example.notes"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            optimization { enable = true }        // R8, chapter 38
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
}
```

- **`namespace`** is the package for generated code such as `R`. **`applicationId`** is the app's identity on devices and in the store. They're usually the same, and the second can never change once you've published.
- **`versionCode`** is an integer that has to increase with every release. **`versionName`** is what people see.
- **Kotlin needs no plugin of its own.** The Android Gradle plugin compiles it. <!-- AGP 9.0+ --> Applying `org.jetbrains.kotlin.android` as older instructions say fails the build. The plugins for Compose and serialization are still separate, and take the version of Kotlin.

> ⚠️ **Gotcha:** An annotation without its plugin does nothing. `@Serializable` without the serialization plugin compiles and then fails at runtime with "Serializer for class ... is not found". `@Composable` functions need `kotlin-compose`, and Room needs KSP.

---

## Dependencies

| | Compiled against | In the app |
|---|---|---|
| `implementation` | yes | yes |
| `debugImplementation` | in debug builds | in debug builds |
| `testImplementation` | by the local tests | no |
| `androidTestImplementation` | by the device tests | in the test app |
| `ksp` | runs at build time to generate code | no |

To see why a library is there, or which version won:

```sh
./gradlew :app:dependencyInsight --configuration debugRuntimeClasspath --dependency lifecycle
```

---

## Build types and variants

Every app has two build types. **debug** is signed with a throwaway key, is debuggable and isn't optimised. **release** is what users get. Give the debug build its own ID, and both can be installed side by side:

```kotlin
// app/build.gradle.kts
android {
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
    }
    buildFeatures { buildConfig = true }
    defaultConfig {
        buildConfigField("String", "API_URL", "\"https://api.example.com\"")
    }
}
```

`BuildConfig.API_URL` and `BuildConfig.DEBUG` are then available in code.

**Product flavors** add a second dimension, such as *free* and *paid*. Each combination is a variant with its own tasks, `assemblePaidRelease`. Do without them as long as you can: they multiply build time and testing.

> ⚠️ **Gotcha:** A debug build of a Compose app is many times slower than a release build. Never judge scrolling or start-up in one.

---

## The manifest

It declares what the system must know without running your code: components, permissions, and requirements.

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />

    <application
        android:name=".NotesApplication"
        android:label="@string/app_name"
        android:icon="@mipmap/ic_launcher"
        android:theme="@style/Theme.Notes"
        android:dataExtractionRules="@xml/data_extraction_rules">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

- **`android:exported`** says whether other apps may start the component. It's mandatory when there's an intent filter. Say `false` for everything that has no reason to be reachable from outside.
- **`android:name=".NotesApplication"`** names your `Application` class, if you have one (chapter 20).
- **`dataExtractionRules`** controls what gets backed up to the cloud and to a new device (chapter 18).

Libraries have manifests too, and the build merges them all into yours. That's where unexpected permissions come from. The result is in `app/build/intermediates/merged_manifests/`, and Android Studio shows it in the *Merged Manifest* tab. To remove something that a library adds:

```xml
<uses-permission
    android:name="android.permission.ACCESS_NETWORK_STATE"
    tools:node="remove" />
```

---

## More than one module

A module is a unit that Gradle compiles separately. For a small app, one is right. Split when builds get slow, or when you want the compiler to enforce a boundary, usually by feature:

```
:app            puts everything together
:core:data      database, network, repositories
:feature:list
:feature:edit
```

Features depend on `core`, never on each other. Library modules use the plugin `com.android.library`, and modules without any Android code use `org.jetbrains.kotlin.jvm`, which builds and tests fastest.

---

## Making it fast

```properties
# gradle.properties
org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8
org.gradle.configuration-cache=true
org.gradle.caching=true
kotlin.code.style=official
```

---

## Rules of thumb

- All versions in the catalog, none in build files.
- Compose versions come from the BOM.
- When an annotation does nothing, a plugin is missing.
- `exported="false"`, unless other apps need it.
- Look at the merged manifest before each release.
- One module until it hurts.
