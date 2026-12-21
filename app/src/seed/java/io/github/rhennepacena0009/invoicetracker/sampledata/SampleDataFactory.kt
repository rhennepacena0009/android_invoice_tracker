package io.github.rhennepacena0009.invoicetracker.sampledata

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentEntity
import java.time.Clock

/** Debug and benchmark builds: adds [SampleInvoices.COUNT] fictional invoices in one transaction. */
fun createSampleDataLoader(database: () -> InvoiceDatabase): SampleDataLoader? =
    RoomSampleDataLoader(database, Clock.systemDefaultZone())

internal class RoomSampleDataLoader(
    private val database: () -> InvoiceDatabase,
    private val clock: Clock,
) : SampleDataLoader {

    override suspend fun addSampleInvoices(): SampleDataResult {
        val db = database()
        val rows = SampleInvoices.generate(clock)
        return try {
            // All or nothing: a second run hits the unique number index and rolls back.
            db.withTransaction {
                rows.forEachIndexed { index, row ->
                    val id = db.invoiceDao().insert(row.invoice)
                    // Through the same checked path the app uses, so sample payments obey every rule.
                    row.payments.forEachIndexed { n, payment ->
                        db.invoiceDao().recordPayment(
                            PaymentEntity(
                                uid = "sample-$index-$n",
                                invoiceId = id,
                                amountCentavos = payment.amountCentavos,
                                recordedAtEpochMillis = payment.recordedAtEpochMillis,
                                requestId = "sample-$index-$n",
                                method = payment.method?.code,
                            ),
                            settleBalance = false,
                        )
                    }
                }
            }
            SampleDataResult.Added(rows.size)
        } catch (_: SQLiteConstraintException) {
            SampleDataResult.AlreadyAdded
        }
    }
}
