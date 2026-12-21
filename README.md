# Offline Invoice Tracker (Android)

A native Android portfolio demo: create, edit, and mark fictional invoices as paid, fully offline.
Kotlin, Jetpack Compose, Room, one app module, one currency (PHP), one fictional business.

Mark Paid only records a status on the phone; it does not move money. Login, sync, analytics, PDFs,
invoice delivery, partial payments, deletes, and multiple currencies are out of scope.

> **Status:** v1 features are complete and pass the local test suite. Nothing has been run on a
> physical phone or emulator yet; see [Not yet run](#not-yet-run).

## The app

```text
Launch → Invoice list
  ├─ New invoice → Add form → Save → List
  └─ Open invoice → Invoice detail
       ├─ Edit → Edit form → Save → Detail
       └─ Mark paid → Confirm → Updated detail → Back to list
```

| Screen | What it does |
|---|---|
| Invoice list | Number, client, amount, due date, and Paid, Unpaid, or Overdue as text. Sorted by due date and grouped by month, under the total still unpaid. Filters: All, Unpaid, Paid. |
| Add/Edit invoice | One shared form with an error under each field. Save turns into a check once the invoice is stored; a failed save keeps every entry. Leaving with unsaved changes asks first. |
| Invoice detail | The full record, plus the paid date once recorded. Mark paid asks for confirmation, and a paid invoice is read-only. |

Phones show one screen at a time. Wide windows (tablets, unfolded foldables, desktop) show the list
and the selected invoice side by side, and the selection survives rotating or folding.

## Technical decisions

- **Exact money.** Amounts are `Long` centavos, parsed with `BigDecimal`. Commas, signs, exponents,
  more than two decimals, zero, and overflow are rejected before any write.
- **Atomic Mark Paid.** A conditional `UPDATE … WHERE paidAtEpochMillis IS NULL` sets the payment
  time once, so repeated taps keep the first timestamp. Edits never touch that column.
- **Unique invoice numbers.** Trimmed, upper-cased with `Locale.ROOT`, and enforced by a unique
  index. Inserts abort on conflict and never replace a row.
- **Room is the only source of truth.** Room `Flow` → repository → ViewModel `StateFlow` → Compose.
  An invoice shows as Paid only after the database reports it.
- **Dates.** The due date is a calendar date (epoch day). The payment time is an instant, shown as a
  date in the phone's time zone.
- **Private drafts.** A draft lives in the ViewModel, so it survives rotation. It is deliberately not
  written to saved instance state, so it is lost if Android kills the app in the background.
- **Overdue is worked out, not stored.** An unpaid invoice is overdue from the day after its due date, by
  the phone's calendar, and the label updates at midnight.
- **Manual dependency injection** through one `AppContainer`.
- **Migrations.** Schema v1 is exported to `app/schemas/`. There is no destructive fallback, so a
  schema change must ship with a tested migration.
- **One fixed palette**, built from the launcher icon's blue, for light and dark themes. A unit test keeps
  text contrast at 4.5:1 or better. Wallpaper colors are off by default so status colors stay consistent.
- **Two-pane layout** uses Material 3 Adaptive's list-detail scaffold, which is still marked
  experimental and may need changes on upgrade.

## Privacy, backup, and limits

- The app requests no system permissions, including internet and storage. The merged manifest
  contains one app-private signature permission added by AndroidX Core.
- Exported components in the release manifest: the launcher activity, and AndroidX's
  `ProfileInstallReceiver`, which requires the system-level `DUMP` permission.
- The database is excluded from cloud backup and device-to-device transfer.
- **There is no backup.** Uninstalling, clearing app data, or losing the phone can lose the records.
- There is no app sign-in and no app-level database encryption. Reassess encryption, access control,
  and recovery before using this for real invoices.

## Requirements

| Tool | Version used |
|---|---|
| JDK | 25 (bundled with Android Studio 2026.2) |
| Gradle / Android Gradle Plugin | 9.9.4 (wrapper, checksum-pinned) / 9.5.3 |
| Kotlin / KSP | 2.5.0 / 2.3.16 |
| compileSdk / targetSdk / minSdk | 37.2 / 37 / 26 |
| Compose BOM / Room / Navigation | 2026.12.00 / 2.8.5 / 2.10.2 |

Set `sdk.dir` in `local.properties` (not committed) or `ANDROID_HOME` to your Android SDK.

## Build and test

```sh
./gradlew testDebugUnitTest lintDebug   # local tests and lint
./gradlew assembleDebug                 # debug APK
./gradlew assembleRelease               # minified, unsigned release APK
./gradlew connectedDebugAndroidTest     # needs a connected phone or emulator
```

`src/sharedTest` holds the Room and full-app tests, which run locally through Robolectric and on a
device. The full-app flow expects a phone-sized screen. **Device tests erase the installed debug
app's invoices**, because each test starts from cleared app data.

| Build type | Use |
|---|---|
| `debug` | Development. The list's ⋮ menu can add 1,000 fictional invoices. |
| `benchmark` | Minified and profileable, with the same sample-data action, for performance checks. Debug-signed; do not distribute. |
| `release` | Minified and unsigned. Contains no sample-data generator. |

## Test results

Recorded 2026-12-20 on macOS, from a fresh `git clone`.

| Check | Result |
|---|---|
| `testDebugUnitTest` | 80 tests passed (JVM and Robolectric) |
| `lintDebug` | No issues |
| Debug, release, benchmark, and device-test APKs | All build |
| Release APK | Sample-data strings absent (present in the benchmark APK) |
| Merged release manifest | Permissions, exported components, and backup rules as described above |

### Not yet run

1. **Airplane-mode walkthrough on a phone.** Create `INV-001` for Sample Studio at ₱2,500.00, edit it
   to ₱2,750.00, mark it paid, force-stop, relaunch, and confirm ₱2,750.00 and Paid.
2. **`connectedDebugAndroidTest`.** Record the device and Android version here.
3. **Performance spot check.** Run `./gradlew installBenchmark`, add the sample invoices, then check
   startup, fast scrolling, and the list refresh after Mark Paid. Record the device, row count,
   method, and observations.

## Checkout on an exFAT drive (macOS)

macOS writes hidden `._*` metadata files on exFAT volumes, and those break Android resource processing inside `build/`.
If your checkout is on exFAT, move build outputs to an APFS disk by adding this to your **user-level** `~/.gradle/gradle.properties`:

```properties
invoiceTracker.buildRoot=/Users/<you>/Library/Caches/InvoiceTracker/build
```

Outputs (APKs, lint and test reports) then land under that folder instead of `app/build/`.

If a build ever reports a resource as missing after you rename a resource folder, the incremental
resource merge kept stale output (and the build cache can replay it). Run once with `--rerun-tasks`.
