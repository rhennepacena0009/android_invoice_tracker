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
import io.github.rhennepacena0009.invoicetracker.data.local.MIGRATION_2_3
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.ReversalResult
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.data.repository.VoidResult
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

/** Upgrades real v1 and v2 database files (schemas from app/schemas/...) and checks every record. */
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

    @Test
    fun migratingFromV2KeepsEveryRowAndBalanceAndGivesEachRecordItsOwnUid() = runTest {
        helper.createDatabase(dbName, 2).apply {
            execSQL(
                "INSERT INTO invoices (id, invoiceNumber, clientName, amountCentavos, dueDateEpochDay) VALUES " +
                    "(1, 'INV-001', 'Sample Studio', 250000, 20800), (2, 'INV-002', 'Example Bakery', 99950, 20900)",
            )
            execSQL(
                "INSERT INTO payments (id, invoiceId, amountCentavos, recordedAtEpochMillis, requestId) VALUES " +
                    "(1, 1, 100000, 1798761600123, 'r-1'), (2, 1, 150000, 1798848000000, 'r-2'), (3, 2, 50, 1798848000001, 'r-3')",
            )
            close()
        }

        // Validates the result against 3.json as it migrates.
        helper.runMigrationsAndValidate(dbName, 3, true, MIGRATION_2_3).use { db ->
            db.query("SELECT COUNT(DISTINCT uid), COUNT(*), MIN(length(uid)), SUM(updatedAtEpochMillis), COUNT(voidedAtEpochMillis) FROM invoices").use {
                it.moveToFirst()
                assertEquals(2, it.getInt(0)) // distinct
                assertEquals(2, it.getInt(1))
                assertEquals(32, it.getInt(2))
                assertEquals(0L, it.getLong(3)) // unknown
                assertEquals(0, it.getInt(4)) // none void
            }
            db.query("SELECT COUNT(DISTINCT uid), COUNT(method), COUNT(reference), COUNT(note) FROM payments").use {
                it.moveToFirst()
                assertEquals(3, it.getInt(0))
                assertEquals(0, it.getInt(1) + it.getInt(2) + it.getInt(3))
            }
            db.query("SELECT COUNT(*) FROM payment_reversals").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }

        val db = Room.databaseBuilder(context, InvoiceDatabase::class.java, dbName)
            .addMigrations(*InvoiceDatabase.MIGRATIONS)
            .build()
        try {
            val repository = RoomInvoiceRepository(db.invoiceDao(), clock) { ZoneOffset.UTC }
            val paid = repository.getInvoice(1)!!
            assertEquals(listOf(100_000L, 150_000L), paid.payments.map(Payment::amountCentavos))
            assertTrue(paid.isPaid && paid.payments.all { it.isActive && it.method == null })
            assertEquals(Instant.ofEpochMilli(1_798_848_000_000), paid.paidAt)
            val partly = repository.getInvoice(2)!!
            assertEquals(99_900L, partly.balanceCentavos)
            assertEquals(null, partly.voided)

            // New rows work next to migrated ones: a reversal, then a void once nothing is paid.
            assertEquals(ReversalResult.Reversed, repository.reversePayment(3, "Entered twice"))
            assertEquals(VoidResult.Voided, repository.voidInvoice(2, "Duplicate of INV-001"))
        } finally {
            db.close()
        }
    }

    @Test
    fun aV1DatabaseUpgradesStraightToV3() = runTest {
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                "INSERT INTO invoices (id, invoiceNumber, clientName, amountCentavos, dueDateEpochDay, paidAtEpochMillis) VALUES " +
                    "(5, 'INV-005', 'Demo Hardware', 1000, 20800, 1798761600000)",
            )
            close()
        }
        helper.runMigrationsAndValidate(dbName, 3, true, MIGRATION_1_2, MIGRATION_2_3).close()

        val db = Room.databaseBuilder(context, InvoiceDatabase::class.java, dbName)
            .addMigrations(*InvoiceDatabase.MIGRATIONS)
            .build()
        try {
            val invoice = RoomInvoiceRepository(db.invoiceDao(), clock) { ZoneOffset.UTC }.getInvoice(5)!!
            assertTrue(invoice.isPaid)
            assertEquals(Instant.ofEpochMilli(1_798_761_600_000), invoice.paidAt)
        } finally {
            db.close()
        }
    }
}
