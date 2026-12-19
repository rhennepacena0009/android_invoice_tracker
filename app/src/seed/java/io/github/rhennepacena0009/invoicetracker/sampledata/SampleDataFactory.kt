package io.github.rhennepacena0009.invoicetracker.sampledata

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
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
            db.withTransaction { rows.forEach { db.invoiceDao().insert(it) } }
            SampleDataResult.Added(rows.size)
        } catch (_: SQLiteConstraintException) {
            SampleDataResult.AlreadyAdded
        }
    }
}
