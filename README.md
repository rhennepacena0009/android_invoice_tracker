# Offline Invoice Tracker (Android)

A native Android portfolio app for a small business that bills in Philippine pesos and needs to know
**who still owes what**. It records invoices and the payments made against them, shows what is
outstanding, overdue, and collected this month, and works entirely offline. Kotlin, Jetpack
Compose, Room, one app module, fictional data only.

Recording a payment only updates the records on the phone; it does not move money. Login, live
sync, analytics, PDFs, invoice delivery, deletes, and multiple currencies are out of scope. Mistakes
are corrected by appending, never by editing history: a payment is reversed, an invoice is voided.

> **Status (v1.2, Safety and Corrections):** 202 JVM and Robolectric tests pass, lint reports no
> issues, and CI passes on the latest commit. The app has been run by hand on one physical phone, a
> Samsung Galaxy A71 on Android 13, including an offline force-stop and restart; see
> [Real-device verification](#real-device-verification) for exactly what was checked there, and
> [Not yet run](#not-yet-run) for what wasn't.

## The problem

A freelancer or small shop sends a handful of invoices a month. Clients often pay in parts and
late. A spreadsheet can't stop you recording more than is owed, or tell at a glance which balances
are past due. This app keeps one exact ledger per invoice and derives everything else from it.

## Features and workflow

```text
Launch → Invoice list (totals, search, filters, sort)
  ├─ New invoice → Form → Save → List
  ├─ ⋮ Backup and restore → Save backup (optional password) / Restore from file / Undo last restore
  └─ Open invoice → Detail (receipt, payment history)
       ├─ Edit → Form → Save → Detail          (only while no payment counts)
       ├─ Record partial payment → Amount, method, reference, note → Detail
       ├─ Mark paid → Confirm exact balance (method, reference, note) → Detail
       ├─ Reverse a payment → Reason → Detail  (stays in the history, no longer counts)
       └─ ⋮ Void invoice → Reason → Detail     (only with no payment counting; final)
```

| Screen | What it does |
|---|---|
| Invoice list | **Outstanding** total and count, **Overdue** (a part of outstanding), and **Collected this month**. Search by invoice number or client. Filters: All, Unpaid, Overdue, Paid, each with a count. Sort by due date (grouped by month), amount due, client, or recently added. Each row shows the balance still owed and a text status: Unpaid, Partly paid, Overdue, Paid, or Void (struck through, listed only under All, left out of every total). Loading, empty, no-match, and retryable error states. |
| Invoice detail | A receipt with the total, paid so far, and balance due (or the paid date), plus the full payment history. **Mark paid** records exactly the remaining balance. **Record partial payment** accepts any amount up to the balance. Both can note how it was paid (Cash, GCash, Maya, Bank transfer, Cheque, Other), a reference number and a note. **Reverse** marks a mistaken payment as reversed, with a reason. **Void invoice** (⋮ menu) takes an unpaid invoice out of the totals, with a reason. |
| Backup and restore | Saves every invoice, payment, reversal and void to one file the user picks (Storage Access Framework), with an optional password. Restores from such a file after showing what it holds, and keeps what was on the phone so the last restore can be undone. |
| Add/Edit invoice | One form with an error under each field, checked on Save. All four fields are required. Invoice numbers are trimmed, upper-cased and unique, up to 30 characters; client names go up to 100. Text over a limit is reported, never cut short. Save turns into a check once stored; a failed save keeps every entry; leaving with unsaved changes asks first. Once any payment exists, the invoice's details are locked. |

Phones show one screen at a time. Wide windows show the list and the selected invoice side by side.

### Screenshots

These are **JVM renders** made with Robolectric's native graphics mode from the real Compose screens
and fictional data, not phone captures. What was seen on a real phone is in
[Real-device verification](#real-device-verification).

| List | Dark | Payment history | Overpayment error |
|---|---|---|---|
| ![Invoice list](docs/screenshots/list.png) | ![Invoice list, dark](docs/screenshots/list-dark.png) | ![Invoice detail with payments](docs/screenshots/detail-payments.png) | ![Record payment dialog rejecting an overpayment](docs/screenshots/record-payment-error.png) |

| Reversed payment in history | Reverse dialog | Void invoice | Backup and restore |
|---|---|---|---|
| ![Payment history with method, reference and a reversed payment](docs/screenshots/detail-reversal.png) | ![Reverse payment dialog asking for a reason](docs/screenshots/reverse-payment-dialog.png) | ![A void invoice with its date and reason](docs/screenshots/detail-void.png) | ![Backup and restore screen](docs/screenshots/backup.png) |

At 320 dp with 200% text, rows and receipt lines stack instead of squeezing names or splitting
amounts: [list](docs/screenshots/list-320dp-200pct-text.png),
[detail](docs/screenshots/detail-320dp-200pct-text.png).

## Architecture

```text
Compose UI (Route → Screen)      one immutable UiState per screen, events up via onEvent
        │  StateFlow, collected with collectAsStateWithLifecycle
        ▼
ViewModel                         combines Room flows with today's date and UI controls
        │  suspend calls / Flow
        ▼
InvoiceRepository                 normalizes input, maps results, owns the clock and time zone
        │
        ▼
Room (InvoiceDao)                 SQL projections, @Transaction payment writes
        │
        ▼
SQLite: invoices.db (app-private storage)
```

- **Room is the only source of truth.** No optimistic updates: an invoice shows as paid only after
  the database reports it.
- **Manual dependency injection** through one `AppContainer`. No DI framework.
- **The list is one SQL query.** It joins each invoice to its aggregated payments, including the sum
  paid inside the current month's window, so the totals and rows come from one consistent snapshot.
  Search, filter, and sort run in memory on that snapshot, and totals ignore the active filter.

### Data model (schema v3)

| Table | Columns | Notes |
|---|---|---|
| `invoices` | `id` PK, `uid` (unique), `invoiceNumber` (unique, normalized), `clientName`, `amountCentavos`, `dueDateEpochDay`, `updatedAtEpochMillis`, `voidedAtEpochMillis`, `voidReason` | No status column: status is derived. |
| `payments` | `id` PK, `uid` (unique), `invoiceId` FK → `invoices.id` (RESTRICT), `amountCentavos`, `recordedAtEpochMillis`, `requestId` (unique), `method`, `reference`, `note` | Append-only. Indexed on `invoiceId`. |
| `payment_reversals` | `id` PK, `uid` (unique), `paymentId` FK → `payments.id` (RESTRICT, unique), `reversedAtEpochMillis`, `reason`, `requestId` (unique) | Append-only. At most one per payment. |

`uid` is a random permanent ID that never changes, unlike the row `id`, so records can later be
matched across phones. `updatedAtEpochMillis` records the last change to an invoice's details.

A payment **counts** (is active) when it has no reversal. Every sum, status and total uses active
payments only. Status is derived, never stored:

| Condition (paid = sum of active payments) | Status |
|---|---|
| invoice is void | Void (wins over everything; owes nothing) |
| paid ≥ total | Paid (never overdue) |
| due date before today's local date | Overdue (includes partly paid) |
| 0 < paid < total | Partly paid |
| otherwise | Unpaid |

An invoice due today is not overdue. Overdue invoices are a subset of outstanding ones.

## Exact money

Amounts are `Long` centavos from input to storage. Input is parsed with `BigDecimal`; commas, signs,
exponents, more than two decimals, zero, and overflow are rejected before any write. Sums of
payments use `Math.addExact`, and list totals use `BigInteger`. There is no `Float` or `Double`
anywhere in the money path. Formatting to `₱1,234.56` happens only at the UI edge.

## Payment invariants

1. **No overpayment.** `InvoiceDao.recordPayment` is a single `@Transaction`. It reads the balance
   and inserts the payment inside one SQLite write transaction, so two competing writers can't both
   fit into the same balance. A test races 20 writers against one invoice.
2. **Mark Paid records the exact remaining balance**, worked out inside that transaction. Once it's
   paid, a repeat tap reports "already paid" and writes nothing.
3. **Duplicate submissions are recorded once.** Each payment dialog creates a request ID when it
   opens and reuses it on retry. The unique `requestId` index makes a repeat return the first
   payment instead of adding another.
4. **Any payment locks the invoice's details.** The update statement includes
   `WHERE NOT EXISTS (SELECT 1 FROM payments …)`, so an editor opened before a payment can't
   overwrite the amount afterwards. The editor then shows that the invoice is locked and keeps the
   draft visible.
5. **Invalid amounts are rejected with a reason:** blank, malformed, more than two decimals, zero,
   or more than the balance ("Enter at most ₱X, the balance still owed").
6. **Corrections append, never rewrite.** Reversing a payment adds a `payment_reversals` row with a
   reason; the payment stays in the history, struck through. A payment is reversed at most once (a
   unique index), and a retry reuses the dialog's request ID. Reversing every payment unlocks the
   invoice's details again.
7. **Void is for invoices with no payment counting, and is final.** It needs a reason, is checked
   inside the same write, and can't be undone. A void invoice keeps its number, so the number is
   never reused; it takes no payments or edits and leaves every total.

How rule 4 came about, from a bug in the first version to the payment ledger:
[case study](docs/case-study-paid-invoice-lock.md).

## Migration from v1

Schema v1 stored a nullable `paidAtEpochMillis` on each invoice. `MIGRATION_1_2`
(`data/local/Migrations.kt`) rebuilds the table without that column and creates `payments`. Room has
no destructive fallback, so a schema change without a migration fails rather than wiping data.

| v1 | v2 |
|---|---|
| Invoice row (any) | Same `id`, number, client, amount, and due date |
| `paidAtEpochMillis = NULL` | No payments (Unpaid or Overdue) |
| `paidAtEpochMillis = t` | One payment of the **full amount** at **exactly `t`**, with request ID `v1-paid-<id>` |

`MigrationTest` builds a real v1 database from the exported `1.json` and checks every mapped value,
including the timestamp to the millisecond. It then runs `runMigrationsAndValidate` against `2.json`
and confirms the migrated data still enforces the payment rules.

### v2 → v3

`MIGRATION_2_3` only adds columns and a table, so no row is rewritten. Each existing invoice and
payment gets its own random `uid` (`lower(hex(randomblob(16)))`), invoices get
`updatedAtEpochMillis = 0` (unknown), and the new payment details stay empty. `MigrationTest` checks
that every row and balance survives, that the uids are distinct, and that a v1 database upgrades
straight to v3.

## Backup and restore

The app has no cloud sync. Moving data to another phone, or keeping a copy off the phone, goes
through a backup file the user saves wherever they choose (Downloads, Google Drive, a computer).

- **Format.** One JSON file: `{format, formatVersion: 1, encryption, payload}`. The payload holds
  every invoice, payment and reversal row, the app version and the export time. Files over 64 MB,
  other formats, and newer format versions are refused with a reason instead of being half read.
- **Password (optional).** With a password, the payload is encrypted with AES-256-GCM using a key
  from PBKDF2-HMAC-SHA256 (600,000 iterations, random 16-byte salt, random 12-byte IV). A wrong
  password and a changed byte both fail the GCM check, so the file is never read as garbage.
  **Without a password the file is plain text**, and anyone who gets it can read every client name
  and amount. There is no password recovery: a forgotten password means that backup can't be read.
- **Checked before restore.** A restore first validates the whole file against the same rules as
  the database: no overpayment, normalized unique numbers, one reversal per payment, void invoices
  with nothing counting, known payment methods. A file that breaks any rule changes nothing.
- **Restore replaces everything** in one database transaction. Before that, the app writes what is
  on the phone to `restore-safety/before-last-restore.json` in its private storage. **Undo last
  restore** puts that back. If the safety copy can't be written, nothing is restored. Only the last
  restore can be undone.
- Restoring is all or nothing; there is no merging of two phones' records yet.

## Build

| Tool | Version used |
|---|---|
| JDK | 25 (bundled with Android Studio); CI uses Temurin 21 |
| Gradle / Android Gradle Plugin | 9.9.4 (wrapper, checksum-pinned) / 9.5.3 |
| Kotlin / KSP | 2.5.0 / 2.3.16 |
| compileSdk / targetSdk / minSdk | 37.2 / 37 / 26 |
| Compose BOM / Room / Navigation | 2026.12.00 / 2.8.5 / 2.10.2 |

Set `sdk.dir` in `local.properties` (not committed) or `ANDROID_HOME` to your Android SDK.

```sh
./gradlew testDebugUnitTest lintDebug   # JVM + Robolectric tests, lint
./gradlew assembleDebug                 # debug APK
./gradlew assembleRelease               # minified, unsigned release APK
./gradlew connectedDebugAndroidTest     # device tests: read "Device tests" first
```

| Build type | Application ID | Use |
|---|---|---|
| `debug` | `io.github.rhennepacena0009.invoicetracker` | Development. The list's ⋮ menu can add 1,000 fictional invoices with mixed payments. **Cleared by device tests.** |
| `benchmark` | `io.github.rhennepacena0009.invoicetracker.benchmark` | Minified and profileable, with the same sample-data action. Installs beside the debug app as "Invoice Tracker Bench". Debug-signed; do not distribute. |
| `release` | `io.github.rhennepacena0009.invoicetracker` | Minified and unsigned. Contains no sample-data generator or fictional invoices. |

### Device tests

`src/sharedTest` holds the Room, migration, and full-app tests. They run locally through
Robolectric and on a device. **On a device they erase the installed debug app's invoices**
(`io.github.rhennepacena0009.invoicetracker`), because the runner clears app data before each test.
Run them only on an emulator or phone whose debug app holds nothing you need. The benchmark app
(`….benchmark`) is a separate install and is not touched.

### Continuous integration

`.github/workflows/android.yml` runs on pushes to `main` and on pull requests, from a clean checkout.
It sets up JDK 21 and the Android SDK, installs platform 37.2, then runs
`./gradlew testDebugUnitTest lintDebug assembleDebug`. Any failure fails the job and uploads the
reports. It reads no secrets and signs nothing. First passing run: 2026-12-21, on commit `2000366`
(tests, lint and debug build in about 3.5 minutes). See the repository's Actions tab for the latest
result.

## Tests

`./gradlew testDebugUnitTest` runs **202 tests** (JVM and Robolectric). Last run: 2026-12-22
on macOS: all passed, and `lintDebug` reported no issues. The last CI run recorded here, 50811249116
on commit `62742d9`, passed with the 199 tests of that commit (tests, lint and debug build); see the
Actions tab for later runs.

| Area | What is covered |
|---|---|
| Money and input | Parsing, centavo rounding rules, overflow, formatting, and totals in `BigInteger` |
| Status | Unpaid / Partly paid / Overdue / Paid / Void, with the due-today, paid-is-never-overdue and reversed-payment edges |
| DAO (real SQLite) | Balance checks, Mark Paid exact remainder, request-ID dedupe, foreign key, edit lock, list projection and month window |
| Repository (real SQLite) | Partial payments adding up to the centavo, overpayment and invalid amounts, duplicate submission, 20 concurrent writers, stale editor after payment, month boundary in a +08:00 zone, data surviving reopen |
| Migration | v1 → v2 and v2 → v3 with real schema files: IDs, amounts, exact paid timestamps, distinct uids, v1 straight to v3, empty database |
| Corrections (real SQLite) | Payment details trimmed, reversal once only, reversed payments counting for nothing, unlock after reversal, void only without active payments, void invoices taking no payments or edits and keeping their number |
| Backup | File format round trip with extreme values, encryption round trip, wrong password, tampered bytes, foreign and newer files, unknown fields skipped, every validation rule; export → restore → undo through real SQLite and files; a bad file or a failed safety copy changing nothing |
| ViewModels | List totals, filters, search, sort, void under All only; detail payment dialogs, payment details, reversal and void flows, validation, double taps, failure and retry with the same request ID; editor lock and void; backup password rules, save, unlock, restore, undo |
| Compose UI (Robolectric) | List states, search, filters, sort menu; detail receipt, history with methods and reversals, payment, reversal and void dialogs; backup screen and password field; editor; full add → edit → pay flow; two-pane flow; the New invoice button growing into the form and back, stepped frame by frame; the search box staying unfocused when the list comes back; the New invoice button's screen-reader name |
| Sample data (debug) | 1,000 rows, unique numbers, every status present, payments never exceeding the amount, all going through the checked write path |

## Real-device verification

Two hand-run sessions on one phone, both on 2026-12-21. The device tests
(`connectedDebugAndroidTest`) were **not** run on it, because they clear the debug app's data.

| Device | Samsung Galaxy A71 (SM-A715F), Android 13 (API 33), One UI 5.1 |
|---|---|

**1. Payment lifecycle, debug build (commit `517c374`).** Through the UI: create an invoice for
₱15,000.00, record a ₱5,000.00 GCash payment, Mark paid (₱10,000.00), reverse both payments with a
reason, then void the invoice with a reason. Balances, statuses and the history updated at each step.
The phone's network was on, so this was not an offline test. The session found two bugs, both fixed
in `62742d9` and checked again on the phone: the keyboard opened by itself when the list came back,
and the New invoice button had no name for screen readers. Its recording shows real records on the
list, so it is private and not published.

**2. Offline persistence, benchmark build (commit `62742d9`).** The `benchmark` variant
(`1.2.0-benchmark`, minified, debug-signed) installs as a separate app with its own empty database,
so the existing debug install and its data were not touched (its install and update times were the
same before and after). Only fictional records were used. Driven over adb (UI taps and typed text)
and screen-recorded:

| Step | Observed |
|---|---|
| Two background invoices, then `DEMO-001` for Sample Studio, ₱15,000.00 | Outstanding went from ₱21,250.50 (2 unpaid) to ₱36,250.50 (3 unpaid) |
| Record a ₱5,000.00 partial payment (GCash) | Partly paid, balance due ₱10,000.00; Edit button gone, details marked locked |
| Mark paid | Recorded ₱10,000.00, the exact remainder; Paid, paid so far ₱15,000.00, two payments in the history |
| Airplane mode on, Wi-Fi off | `airplane_mode_on=1`, `wifi_on=0`; no active network; a ping failed |
| `am force-stop`, then `am start -W` | Process gone after the stop; relaunch reported a cold start with a new process |
| After the relaunch, still offline | `DEMO-001` still Paid with both payments (₱5,000.00 GCash, ₱10,000.00); Collected this month ₱15,000.00; Outstanding ₱21,250.50 (2 unpaid) |

Airplane mode and Wi-Fi were restored afterwards. A 71-second captioned walkthrough was cut from
this session's recording, with typing trimmed; see [Demo video](#demo-video).

**Limits of these checks:** one phone and one Android version; a debug-signed build, not a signed
release; driven through adb rather than by a person's fingers; overpayment refusal, TalkBack,
upgrades, backup round trips and performance were not tried on the device (see below).

## Privacy, security, and limits

- **Offline only.** No internet permission, no analytics, crash reporting, sync, or ads, and no
  network libraries.
- **Storage.** Data lives in the app's private database, `invoices.db`. It is excluded from cloud
  backup and from device-to-device transfer, on Android 11 and lower as well as 12+.
- **Exported components.** Only the launcher activity, plus AndroidX's `ProfileInstallReceiver`,
  which requires the system-level `DUMP` permission.
- **Logging.** The app logs nothing: no invoice numbers, client names, or amounts.
- **No app-level encryption and no sign-in.** The database is protected only by Android's app
  sandbox and the device's own encryption and lock screen.
- **Backups are manual.** Android's own backup still excludes the data, so uninstalling, clearing
  app data, or losing the phone loses everything since the last backup file. The undo copy kept
  before a restore lives in the same private storage and is excluded too.
- **Backup files leave the sandbox.** Wherever the user saves one, its protection is that place's
  plus, if set, the backup password. Without a password the file is readable text.
- Payments can't be edited or removed; a mistake is reversed and stays visible in the history.
  Voiding can't be undone.
- Sample data is fictional. Don't enter real client records while evaluating the app.

## Performance

The list is one indexed SQL query feeding a `LazyColumn` with stable keys. Nothing was optimized
speculatively, and **no benchmark numbers have been measured yet**.

Method for the pending check (on a phone, not an emulator):

1. `./gradlew installBenchmark`, open "Invoice Tracker Bench", ⋮ → add 1,000 sample invoices.
2. Cold start: `adb shell am start -W -n io.github.rhennepacena0009.invoicetracker.benchmark/io.github.rhennepacena0009.invoicetracker.MainActivity`,
   five runs after `am force-stop`; record the median `TotalTime`.
3. Scrolling: fling the list top to bottom with
   `adb shell dumpsys gfxinfo io.github.rhennepacena0009.invoicetracker.benchmark reset`
   before and `… gfxinfo …` after; record janky frames and the 90th percentile.
4. Refresh after a payment: record a partial payment and note how long until totals update.
5. Record the device, Android version, and row count next to the numbers.

## Not yet run

1. **Overpayment refusal on a phone.** Record a partial payment, then try one centavo more than the
   balance and confirm it's refused. (The offline partial → paid → force-stop → relaunch part was
   run; see [Real-device verification](#real-device-verification).)
2. **Upgrade from v1 on a device.** Install the v1 build, add an unpaid and a paid invoice, install
   this build over it (don't uninstall), and confirm both invoices and the original paid date.
3. **`connectedDebugAndroidTest`** on a disposable emulator (see [Device tests](#device-tests)).
4. **TalkBack and large-text pass** on a phone.
5. **Performance check** (above).
6. **Upgrade from v1.1 (schema v2) on a device**, as in step 2, then check payments and balances.
7. **Backup round trip between two phones**, through a real document provider (Downloads and
   Google Drive): save with and without a password, restore on the other phone, undo the restore.
8. **Password timing.** How long 600,000 PBKDF2 iterations take on a low-end phone; the tests use
   1,000 iterations for speed, so this is unmeasured.

## Demo video

[![Three frames from the demo: the list, a partly paid invoice, and the list after an offline restart](docs/demo/poster.png)](docs/demo/portfolio-demo.mp4)

**[Watch the 71-second demo (MP4, 1.2 MB)](docs/demo/portfolio-demo.mp4)**: a silent, captioned
walkthrough recorded on the Galaxy A71 in session 2 above. It shows the list and its totals,
creating `DEMO-001`, a ₱5,000.00 partial payment, Mark paid with the history and the edit lock,
the offline force-stop and cold restart, and the final totals. Typing is cut out; nothing else is
staged. All records in it are fictional, and the clock and notification icons are covered.

## Checkout on an exFAT drive (macOS)

macOS writes hidden `._*` metadata files on exFAT volumes, and those break Android resource
processing inside `build/`. If your checkout is on exFAT, move build outputs to an APFS disk by
adding this to your **user-level** `~/.gradle/gradle.properties`:

```properties
invoiceTracker.buildRoot=/Users/<you>/Library/Caches/InvoiceTracker/build
```

Outputs (APKs, lint and test reports) then land under that folder instead of `app/build/`.

If a build reports a resource as missing after you rename a resource folder, the incremental
resource merge kept stale output. Run once with `--rerun-tasks`.
