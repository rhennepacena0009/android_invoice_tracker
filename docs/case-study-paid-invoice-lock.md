# Case study: a paid invoice that could still be edited

A short engineering note on one bug in the first version of the Offline Invoice Tracker, how it was
fixed in the database instead of the UI, and how the fix grew into today's payment ledger.

## The problem

In the first version (slices 3 and 4, commits `0f7bcfc` and `f99f496`), an invoice stored its
payment as one nullable column, `paidAtEpochMillis`. The detail screen always showed an Edit
button, and the editor saved with:

```sql
UPDATE invoices
SET invoiceNumber = :invoiceNumber, clientName = :clientName,
    amountCentavos = :amountCentavos, dueDateEpochDay = :dueDateEpochDay
WHERE id = :id
```

`paidAtEpochMillis` was deliberately left out of the `SET` list, so an edit could never un-pay an
invoice. But everything else could still change after payment. The amount of a paid invoice could be
raised or lowered, and the invoice would still show as Paid, because status came from
`paidAtEpochMillis` alone. The record would then no longer match the money actually collected.

Hiding the Edit button would not have been enough. An editor opened *before* Mark paid, such as
the second pane on a wide screen or a form left open, could still save *after* it.

## The fix: make the rule part of the write

Commit `fa65852` put the condition into the statement itself:

```sql
WHERE id = :id AND paidAtEpochMillis IS NULL
```

SQLite runs a single `UPDATE` atomically, so there is no window between "is it paid?" and "write
the change". That window would exist if the check were done in Kotlin first. The DAO returns the
number of rows changed. When it is 0, the repository looks the invoice up to say why: `NotFound` if
it is gone, `AlreadyPaid` if it is locked. The UI then reacts:

- the editor opens read-only for a paid invoice;
- a draft rejected as paid stays on screen with the reason and a way back, so nothing typed is
  silently lost.

## From one column to a payment ledger

v1.1 (`f40b414`) replaced `paidAtEpochMillis` with an append-only `payments` table, to support
partial payments:

- **Migration.** `MIGRATION_1_2` turns each paid v1 invoice into one payment of the full amount at
  exactly the old timestamp. `MigrationTest` checks this down to the millisecond.
- **The lock widened to any payment.** A partly paid invoice is locked too:
  `AND NOT EXISTS (SELECT 1 FROM payments WHERE invoiceId = :id)`.
- **Atomic payment writes.** `InvoiceDao.recordPayment` is one `@Transaction`. It reads the balance
  and inserts the payment in the same write, so two writers can't both fit into one balance. Mark
  paid records exactly the remainder, worked out inside that transaction. A unique `requestId`
  makes a retried tap return the first payment instead of adding a second.

v1.2 (`294908b`) added corrections without rewriting history:

- **Reversals.** A mistaken payment is reversed by appending a `payment_reversals` row with a
  reason. The payment stays visible in the history, struck through.
- **Void.** An invoice with no active payments can be voided, with a reason.

Only *active* (unreversed) payments count, and the lock follows them. Today's statement:

```sql
UPDATE invoices SET …, updatedAtEpochMillis = :nowMillis
WHERE id = :id AND voidedAtEpochMillis IS NULL
  AND NOT EXISTS (SELECT 1 FROM <active payments> AS a WHERE a.invoiceId = :id)
```

So the only way to change a paid invoice's details is to reverse every payment first, and those
reversals stay on record.

## Regression tests

These run against real SQLite through Robolectric, and all of them pass in the current 199-test
suite. CI run 50811249116 on `62742d9` was green.

| Test | What it pins down |
|---|---|
| `InvoiceDaoTest.anyPaymentLocksTheDetails` | The `UPDATE` changes nothing once any payment exists |
| `RoomInvoiceRepositoryTest.savingADraftOpenedBeforeAnyPaymentIsRejectedAndChangesNothing` | The stale-editor race: a form opened before a payment can't save after it |
| `RoomInvoiceRepositoryTest.editingAPaidInvoiceToATakenNumberReportsLockedNotDuplicate` | The lock is reported ahead of a duplicate-number error |
| `CorrectionsRepositoryTest.reversingEveryPaymentUnlocksTheDetailsAgain` | Only active payments lock |
| `RoomInvoiceRepositoryTest.competingWritersNeverOverpay` | 20 concurrent writers against one balance never overpay |
| `InvoiceEditorViewModelTest`: "an already paid invoice opens read-only and never writes", "a partly paid invoice is locked too", "a draft saved after payment is rejected, stays visible, and can only be left" | The UI follows what the database decided |
| `InvoiceEditorScreenTest`: "a draft rejected as paid stays visible, explains why, and offers only a way back" | The same, on the rendered screen |
| `MigrationTest` | v1 paid invoices become one full payment at the original time; v2 → v3 keeps every balance |

The Room and migration tests live in `src/sharedTest` and can also run on a device. That run hasn't
happened yet, because the device runner clears the debug app's data.

On a real phone (Samsung Galaxy A71, Android 13, benchmark build of `62742d9`), recording a partial
payment removed the Edit button and showed "Details are locked because a payment has been recorded".
Paid status and both payments survived a force-stop and a cold restart in airplane mode.

## Trade-offs and limits

- **Fixing a paid invoice is deliberately awkward.** To correct a typo, reverse every payment, edit,
  and record the payments again. Or void the invoice and create a new one. Each step leaves a
  record.
- **Edits to unpaid invoices aren't kept as history.** Only `updatedAtEpochMillis` records when the
  details last changed.
- **The guarantees are per phone.** There is no sync. Two phones exchange data only by restoring a
  whole backup, which is checked against these same rules first.
