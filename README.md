# Offline Invoice Tracker (Android)

A native Android portfolio app for a small business that bills in Philippine pesos and needs to know
**who still owes what**. It records invoices and the payments made against them, shows what is
outstanding, overdue, and collected this month, and works entirely offline. Kotlin, Jetpack
Compose, Room, one app module, fictional data only.

Recording a payment only updates the records on the phone; it does not move money. Login, sync,
analytics, PDFs, invoice delivery, deletes, refunds, and multiple currencies are out of scope.

> **Status (v1.1, Collection Management):** all features pass the local JVM and Robolectric test
> suite and lint. Nothing has been run on a physical phone or emulator yet; see
> [Not yet run](#not-yet-run).

## The problem

A freelancer or small shop sends a handful of invoices a month. Clients often pay in parts and
late. A spreadsheet can't stop you recording more than is owed, or tell at a glance which balances
are past due. This app keeps one exact ledger per invoice and derives everything else from it.

## Features and workflow

```text
Launch → Invoice list (totals, search, filters, sort)
  ├─ New invoice → Form → Save → List
  └─ Open invoice → Detail (receipt, payment history)
       ├─ Edit → Form → Save → Detail          (only while no payment is recorded)
       ├─ Record partial payment → Amount → Detail
       └─ Mark paid → Confirm exact balance → Detail
```

| Screen | What it does |
|---|---|
| Invoice list | **Outstanding** total and count, **Overdue** (a part of outstanding), and **Collected this month**. Search by invoice number or client. Filters: All, Unpaid, Overdue, Paid, each with a count. Sort by due date (grouped by month), amount due, client, or recently added. Each row shows the balance still owed and a text status: Unpaid, Partly paid, Overdue, or Paid. Loading, empty, no-match, and retryable error states. |
| Invoice detail | A receipt with the total, paid so far, and balance due (or the paid date), plus the full payment history. **Mark paid** records exactly the remaining balance. **Record partial payment** accepts any amount up to the balance. |
| Add/Edit invoice | One form with an error under each field. Save turns into a check once stored; a failed save keeps every entry; leaving with unsaved changes asks first. Once any payment exists, the invoice's details are locked. |

Phones show one screen at a time. Wide windows show the list and the selected invoice side by side.

### Screenshots

These are **JVM renders** made with Robolectric's native graphics mode from the real Compose screens
and fictional data. They are not captures from a phone, which hasn't been tested yet.

| List | Dark | Payment history | Overpayment error |
|---|---|---|---|
| ![Invoice list](docs/screenshots/list.png) | ![Invoice list, dark](docs/screenshots/list-dark.png) | ![Invoice detail with payments](docs/screenshots/detail-payments.png) | ![Record payment dialog rejecting an overpayment](docs/screenshots/record-payment-error.png) |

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

### Data model (schema v2)

| Table | Columns | Notes |
|---|---|---|
| `invoices` | `id` PK, `invoiceNumber` (unique, normalized), `clientName`, `amountCentavos`, `dueDateEpochDay` | No status column: status is derived. |
| `payments` | `id` PK, `invoiceId` FK → `invoices.id` (RESTRICT), `amountCentavos`, `recordedAtEpochMillis`, `requestId` (unique) | Append-only. Indexed on `invoiceId`. |

Status is derived, never stored:

| Condition (paid = sum of payments) | Status |
|---|---|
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

`./gradlew testDebugUnitTest` runs **140 tests** (JVM and Robolectric). Last run: 2026-12-21
on macOS: all passed, and `lintDebug` reported no issues.

| Area | What is covered |
|---|---|
| Money and input | Parsing, centavo rounding rules, overflow, formatting, and totals in `BigInteger` |
| Status | Unpaid / Partly paid / Overdue / Paid, with the due-today and paid-is-never-overdue edges |
| DAO (real SQLite) | Balance checks, Mark Paid exact remainder, request-ID dedupe, foreign key, edit lock, list projection and month window |
| Repository (real SQLite) | Partial payments adding up to the centavo, overpayment and invalid amounts, duplicate submission, 20 concurrent writers, stale editor after payment, month boundary in a +08:00 zone, data surviving reopen |
| Migration | v1 → v2 with real schema files: IDs, amounts, exact paid timestamps, empty database |
| ViewModels | List totals, filters, search, sort; detail payment dialogs, validation, double taps, failure and retry with the same request ID; editor lock |
| Compose UI (Robolectric) | List states, search, filters, sort menu; detail receipt, history, dialogs; editor; full add → edit → pay flow; two-pane flow |
| Sample data (debug) | 1,000 rows, unique numbers, every status present, payments never exceeding the amount, all going through the checked write path |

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
- **No recovery.** Because backups are excluded, uninstalling, clearing app data, or losing the
  phone loses the records, and there is no way to restore them.
- Payments can't be edited or removed (no refunds or corrections yet). A mistaken payment stays in
  the history.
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

1. **Airplane-mode walkthrough on a phone.** Create `INV-001` for Sample Studio at ₱2,500.00. Record
   ₱1,000.00, confirm Partly paid and ₱1,500.00 due, then try ₱1,500.01 and confirm it's refused.
   Mark it paid, force-stop, relaunch, and confirm two payments and Paid.
2. **Upgrade from v1 on a device.** Install the v1 build, add an unpaid and a paid invoice, install
   this build over it (don't uninstall), and confirm both invoices and the original paid date.
3. **`connectedDebugAndroidTest`** on a disposable emulator (see [Device tests](#device-tests)).
4. **TalkBack and large-text pass** on a phone.
5. **Performance check** (above).

## 60–90 second demo

1. (0–10 s) Open the list with sample data: point at Outstanding, Overdue, and Collected this month.
2. (10–25 s) Type a client name in search, then tap the Overdue filter; switch sort to Amount due.
3. (25–45 s) Open an overdue invoice and record a partial payment. Show the balance and the history
   update, and the Edit button disappearing.
4. (45–60 s) Try to record more than the balance and show the error. Then tap Mark paid and show
   the dialog quoting the exact remaining amount.
5. (60–75 s) Back on the list, show the totals updated. Turn on airplane mode to show nothing changes.
6. (75–90 s) Optional: rotate or switch to dark mode, or open on a tablet for the two-pane layout.

Record with fictional sample data only.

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
