# Offline Invoice Tracker (Android)

A native Android portfolio demo: create, edit, and mark fictional invoices as paid, fully offline.
Kotlin, Jetpack Compose, Room, single app module. One currency (PHP), one fictional business.

> **Status:** work in progress. The three screens work: invoice list, shared add/edit form, and
> detail with Mark Paid. 70 local tests pass (JVM + Robolectric). Not yet done: the debug-only
> sample data, the README walkthrough, and checks on a real device (airplane-mode run,
> `connectedDebugAndroidTest`), which have not been run.

## Requirements

| Tool | Version used |
|---|---|
| JDK | 25 (the JBR bundled with Android Studio 2026.2) |
| Android Gradle Plugin | 9.5.3 (Gradle 9.9.4 via wrapper, checksum-pinned) |
| Kotlin | 2.5.0 |
| compileSdk / targetSdk / minSdk | 37.2 / 37 / 26 |

## Build

```sh
./gradlew assembleDebug           # debug APK
./gradlew testDebugUnitTest lintDebug
```

Set `sdk.dir` in `local.properties` (not committed) or `ANDROID_HOME` to your Android SDK.

### Checkout on an exFAT drive (macOS)

macOS writes hidden `._*` metadata files on exFAT volumes, and those break Android resource processing inside `build/`.
If your checkout is on exFAT, move build outputs to an APFS disk by adding this to your **user-level** `~/.gradle/gradle.properties`:

```properties
invoiceTracker.buildRoot=/Users/<you>/Library/Caches/InvoiceTracker/build
```

Outputs (APKs, lint and test reports) then land under that folder instead of `app/build/`.

If a build ever reports a resource as missing after you rename a resource folder, the incremental
resource merge kept stale output (and the build cache can replay it). Run once with `--rerun-tasks`.
