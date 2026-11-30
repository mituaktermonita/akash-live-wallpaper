# Akash — evidence-based Flutter/Android version matrix

Retrieved 2026-11-30 (UTC). Scope: a new Flutter Android app with `minSdk 26` and a native Kotlin Android live-wallpaper module. All version strings below were read from official endpoints on that date; pre-release/build metadata (`-alpha*`, `-beta*`, `-RC*`) is excluded from "stable".

## Recommended matrix (latest stable components)

| Component | Exact version | Evidence / constraint | Source |
|---|---|---|---|
| Flutter SDK (stable) | `3.50.1` | `current_release.stable` hash resolves to `version: 3.50.1`, `release_date: 2026-11-20T00:24:27.186534Z`. | [1] |
| Dart SDK (bundled) | `3.14.0` | `dart_sdk_version` on the same stable release record. | [1] |
| Android Gradle Plugin (AGP) | `9.5.3` | Newest non-pre-release in Google Maven `com/android/tools/build/gradle` metadata; the `<latest>`/`release` tag is `9.6.0-alpha07`, which is an alpha and is deliberately not used. | [2] |
| Gradle wrapper | `9.6.0` | AGP 9.5 compatibility table gives Gradle **minimum 9.6.0 / default 9.6.0**; the distribution URL resolves successfully. Gradle's own "current" is 9.9.3, but AGP 9.5 pins 9.6.0. | [3][4][16] |
| Kotlin Gradle plugin (KGP) | `2.4.21` | Newest stable in Maven Central `kotlin-gradle-plugin` metadata (`2.5.0-RC2` is a release candidate and is excluded); Kotlin's own docs use 2.4.21 in the plugin examples. | [6][7] |
| `geolocator` | `14.1.2` | pub.dev API `latest.version`; Dart SDK `^3.5.0`, Flutter `>=2.8.0`; published 2026-10-19. | [9] |
| `flutter_lints` | `6.0.0` | pub.dev API `latest.version`; Dart SDK `^3.8.0`. | [10] |
| `minSdk` | `26` (given) | Flutter 3.50.1 template default is 24, so 26 is above the framework floor. | [11] |
| `compileSdk` / `targetSdk` | `36` / `36` | Flutter 3.50.1 tool constants; AGP 9.5 supports API levels up to 37. | [11][3] |
| NDK | `28.2.13676358` | Flutter 3.50.1 `ndkVersion`; identical to AGP 9.5's default NDK. | [11][3] |
| Java target | `17` | Flutter 3.50.1 template `JavaVersion.VERSION_17` / `JvmTarget.JVM_17`; AGP 9.5 minimum/default JDK is 17. | [13][3] |

## Compatibility justification

- **Dart/pub constraints hold:** Dart 3.14.0 satisfies `geolocator` 14.1.2's `sdk: ^3.5.0` and `flutter_lints` 6.0.0's `sdk: ^3.8.0`; both are therefore installable on Flutter 3.50.1 without dependency overrides.[1][9][10]
- **Kotlin ↔ Gradle / AGP:** KGP 2.4.21 is fully supported on Gradle 7.6.3–9.7.0 and AGP 8.5.2–9.3.1. The chosen Gradle 9.6.0 is inside that range; AGP 9.5.3 is above the documented AGP maximum, so Kotlin warns that newer versions may produce deprecation warnings or missing new features — it is not a hard incompatibility.[7][8]
- **Flutter tooling caveat (important):** Flutter 3.50.1's own constants are AGP `9.3.1`, KGP `2.4.20`, Gradle `9.5.0`; it only "knows" AGP up to 9.4 and Gradle up to 9.5.0, and `getGradleVersionFor()` falls back to 9.5.0 for newer AGP. With AGP 9.5.3 you **must** pin the wrapper to 9.6.0 explicitly (otherwise Flutter's wrapper injection can write an insufficient 9.5.0), and expect "newer than known" warnings from `flutter` — not a build failure.[11]
- **Zero-warning alternative:** if a warning-free Flutter 3.50.1 toolchain is preferred over newest AGP, use AGP `9.3.1` (minimum/default Gradle 9.5.0), Gradle `9.5.0`, KGP `2.4.20` — exactly the Flutter 3.50.1 template defaults, and inside KGP's fully-supported AGP range.[11][15][7]

## Exact build files

`android/gradle/wrapper/gradle-wrapper.properties` — Flutter 3.50.1's template with the Gradle version substituted (9.6.0 `-all.zip` distribution verified available):[14][11][17]

```properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-9.6.0-all.zip
```

`android/settings.gradle.kts` — Flutter 3.50.1's Kotlin-DSL template with `{{agpVersion}}` → `9.5.3` and `{{kotlinVersion}}` → `2.4.21`:[12]

```kotlin
pluginManagement {
    val flutterSdkPath = run {
        val properties = java.util.Properties()
        file("local.properties").inputStream().use { properties.load(it) }
        val flutterSdkPath = properties.getProperty("flutter.sdk")
        require(flutterSdkPath != null) { "flutter.sdk not set in local.properties" }
        flutterSdkPath
    }
    includeBuild("$flutterSdkPath/packages/flutter_tools/gradle")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("dev.flutter.flutter-plugin-loader") version "1.0.0"
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
}

include(":app")
```

Groovy equivalent of the plugin declarations (`android/settings.gradle`), if the project uses Groovy DSL:

```groovy
plugins {
    id "dev.flutter.flutter-plugin-loader" version "1.0.0"
    id "com.android.application" version "9.5.3" apply false
    id "org.jetbrains.kotlin.android" version "2.4.21" apply false
}
include ":app"
```

`android/app/build.gradle.kts` — based on Flutter 3.50.1's template, with `minSdk = 26` for this app and the Kotlin Android plugin applied so the native wallpaper sources compile (its version is resolved from `settings.gradle.kts`):[13][11][8]

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

android {
    namespace = "com.example.akash" // replace with the app's namespace
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "com.example.akash" // replace
        minSdk = 26
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}
```

Groovy module declarations (`android/app/build.gradle`) — `classpath`/`plugins` equivalents:

```groovy
plugins {
    id 'com.android.application'
    id 'org.jetbrains.kotlin.android'
    id 'dev.flutter.flutter-gradle-plugin'
}
android {
    defaultConfig {
        minSdkVersion 26
    }
}
```

For the zero-warning alternative, substitute AGP `9.3.1`, KGP `2.4.20`, and `gradle-9.5.0-all.zip` in the snippets above.[11][15]

## Sources

[1] https://storage.googleapis.com/flutter_infra_release/releases/releases_linux.json
[2] https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml
[3] https://developer.android.com/build/releases/agp-9-5-0-release-notes
[4] https://services.gradle.org/distributions/gradle-9.6.0-bin.zip
[6] https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-gradle-plugin/maven-metadata.xml
[7] https://kotlinlang.org/docs/_llms/gradle-configure-project.txt
[8] https://kotlinlang.org/docs/gradle-configure-project.html
[9] https://pub.dev/api/packages/geolocator
[10] https://pub.dev/api/packages/flutter_lints
[11] https://raw.githubusercontent.com/flutter/flutter/3.50.1/packages/flutter_tools/lib/src/android/gradle_utils.dart
[12] https://raw.githubusercontent.com/flutter/flutter/3.50.1/packages/flutter_tools/templates/app/android.tmpl/settings.gradle.kts.tmpl
[13] https://raw.githubusercontent.com/flutter/flutter/3.50.1/packages/flutter_tools/templates/app/android-kotlin.tmpl/app/build.gradle.kts.tmpl
[14] https://raw.githubusercontent.com/flutter/flutter/3.50.1/packages/flutter_tools/templates/app/android.tmpl/gradle/wrapper/gradle-wrapper.properties.tmpl
[15] https://developer.android.com/build/releases/agp-9-3-0-release-notes
[16] https://services.gradle.org/versions/current
[17] https://services.gradle.org/distributions/gradle-9.6.0-all.zip
