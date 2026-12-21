package io.github.rhennepacena0009.invoicetracker.data

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.local.MIGRATION_1_2
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.Payment
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Upgrades a real v1 database file (schema from app/schemas/.../1.json) and checks every record. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        InvoiceDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "migration-test.db"
    private val clock = Clock.fixed(Instant.parse("2027-02-01T00:00:00Z"), ZoneOffset.UTC)

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun migratingFromV1KeepsEveryInvoiceAndTurnsEachPaidTimestampIntoExactlyOneFullPayment() = runTest {
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                "INSERT INTO invoices (id, invoiceNumber, clientName, amountCentavos, dueDateEpochDay, paidAtEpochMillis) VALUES " +
                    "(3, 'INV-003', 'Sample Studio', 250050, 20833, NULL), " +
                    "(7, 'INV-007', 'Example Bakery', 99950, 20800, 1798761600123), " +
                    "(9, 'INV-009', 'Demo Hardware', ${Long.MAX_VALUE}, 20900, 1798848000000)",
            )
            close()
        }

        // Validates the result against 2.json (tables, columns, keys and indices) as it migrates.
        helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2).close()

        val db = Room.databaseBuilder(context, InvoiceDatabase::class.java, dbName)
            .addMigrations(*InvoiceDatabase.MIGRATIONS)
            .build()
        try {
            val repository = RoomInvoiceRepository(db.invoiceDao(), clock) { ZoneOffset.UTC }

            val unpaid = repository.getInvoice(3)!!
            assertEquals("INV-003", unpaid.invoiceNumber)
            assertEquals("Sample Studio", unpaid.clientName)
            assertEquals(250_050L, unpaid.amountCentavos)
            assertEquals(LocalDate.ofEpochDay(20_833), unpaid.dueDate)
            assertTrue(unpaid.payments.isEmpty())

            val paid = repository.getInvoice(7)!!
            assertEquals(99_950L, paid.amountCentavos)
            assertEquals(listOf(99_950L), paid.payments.map(Payment::amountCentavos))
            assertEquals(Instant.ofEpochMilli(1_798_761_600_123), paid.paidAt) // original timestamp, to the millisecond
            assertTrue(paid.isPaid && paid.isLocked)

            val huge = repository.getInvoice(9)!!
            assertEquals(Long.MAX_VALUE, huge.paidCentavos)
            assertEquals(0L, huge.balanceCentavos)

            // Paid stays paid: no further payment fits, and a migrated paid invoice stays read-only.
            assertEquals(PaymentResult.AlreadyPaid, repository.markPaid(7))
            assertEquals(SaveResult.Locked, repository.update(7, InvoiceInput("INV-007", "Other", 1, LocalDate.ofEpochDay(20_800))))

            // The unpaid invoice works normally, and new invoices get IDs after the highest v1 ID.
            assertEquals(PaymentResult.Recorded(paymentId = 3, amountCentavos = 50L), repository.recordPayment(3, 50))
            val created = repository.create(InvoiceInput("INV-010", "Mock Print Shop", 1_000, LocalDate.ofEpochDay(20_900)))
            assertEquals(SaveResult.Saved(10), created)
            // The unique number rule survived the table rebuild.
            assertEquals(SaveResult.DuplicateNumber, repository.create(InvoiceInput("inv-003", "Dup", 1, LocalDate.ofEpochDay(1))))
        } finally {
            db.close()
        }
    }

    @Test
    fun anEmptyV1DatabaseMigratesToAnEmptyV2Database() {
        helper.createDatabase(dbName, 1).close()

        helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2).use { db ->
            db.query("SELECT (SELECT COUNT(*) FROM invoices) + (SELECT COUNT(*) FROM payments)").use { cursor ->
                cursor.moveToFirst()
                assertEquals(0, cursor.getInt(0))
            }
        }
    }
}
