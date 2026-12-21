package io.github.rhennepacena0009.invoicetracker.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDao
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentWrite
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InvoiceDaoTest {

    private lateinit var db: InvoiceDatabase
    private lateinit var dao: InvoiceDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, InvoiceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.invoiceDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun insertWithAnExistingInvoiceNumberFailsAndLeavesTheFirstInvoiceUntouched() = runTest {
        val firstId = dao.insert(invoice(number = "INV-001", client = "Sample Studio", amount = 250_000))

        val error = try {
            dao.insert(invoice(number = "INV-001", client = "Other", amount = 1))
            null
        } catch (e: SQLiteConstraintException) {
            e
        }

        assertNotNull("second insert must be rejected", error)

        val stored = dao.getById(firstId)!!.invoice
        assertEquals("Sample Studio", stored.clientName)
        assertEquals(250_000L, stored.amountCentavos)
        assertEquals(1, dao.observeList(0, Long.MAX_VALUE).first().size)
    }

    @Test
    fun aPaymentIsRecordedOnlyWithinTheBalanceAndMarkPaidRecordsExactlyTheRest() = runTest {
        val id = dao.insert(invoice(amount = 250_000))

        assertEquals(PaymentWrite.Recorded(1, 100_000), dao.pay(id, 100_000, "a", nowMillis = 1_000))
        assertEquals(PaymentWrite.ExceedsBalance(150_000), dao.pay(id, 150_001, "b", nowMillis = 2_000))
        assertEquals(PaymentWrite.InvalidAmount, dao.pay(id, 0, "c", nowMillis = 2_000))
        assertEquals(PaymentWrite.InvalidAmount, dao.pay(id, -5, "d", nowMillis = 2_000))
        assertEquals(PaymentWrite.Recorded(2, 150_000), dao.pay(id, null, "e", nowMillis = 3_000))
        assertEquals(PaymentWrite.FullyPaid, dao.pay(id, null, "f", nowMillis = 4_000))
        assertEquals(PaymentWrite.FullyPaid, dao.pay(id, 1, "g", nowMillis = 4_000))

        val stored = dao.getById(id)!!
        assertEquals(listOf(100_000L, 150_000L), stored.payments.map { it.payment.amountCentavos })
        assertEquals(listOf(1_000L, 3_000L), stored.payments.map { it.payment.recordedAtEpochMillis })
    }

    @Test
    fun repeatingARequestIdReturnsTheFirstPaymentAndStoresNothingNew() = runTest {
        val id = dao.insert(invoice(amount = 250_000))

        assertEquals(PaymentWrite.Recorded(1, 50_000), dao.pay(id, 50_000, "tap-1", nowMillis = 1_000))
        assertEquals(PaymentWrite.AlreadyRecorded(1, 50_000), dao.pay(id, 50_000, "tap-1", nowMillis = 1_001))

        assertEquals(1, dao.getById(id)!!.payments.size)
    }

    @Test
    fun aPaymentForAMissingInvoiceIsRefused() = runTest {
        assertEquals(PaymentWrite.InvoiceMissing, dao.pay(42, 100, "x", nowMillis = 1))
    }

    @Test
    fun theForeignKeyRejectsAPaymentRowWithoutItsInvoice() {
        // Room turns foreign keys on; this bypasses the DAO's own check to prove the database enforces it.
        val error = runCatching {
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO payments (invoiceId, amountCentavos, recordedAtEpochMillis, requestId) VALUES (99, 1, 1, 'orphan')",
            )
        }.exceptionOrNull()

        assertTrue("orphan payment must be rejected, got $error", error is SQLiteConstraintException)
    }

    @Test
    fun updatingAnInvoiceWithoutPaymentsChangesItsDetails() = runTest {
        val id = dao.insert(invoice(amount = 250_000))

        assertEquals(1, dao.updateDetails(id, "INV-001", "Sample Studio", 275_000, dueDateEpochDay = 20_500, nowMillis = 5))

        val stored = dao.getById(id)!!.invoice
        assertEquals(275_000L, stored.amountCentavos)
        assertEquals(20_500L, stored.dueDateEpochDay)
    }

    @Test
    fun anyPaymentLocksTheDetails() = runTest {
        val id = dao.insert(invoice(amount = 250_000))
        dao.pay(id, 1, "first", nowMillis = 1_000) // even one centavo
        val before = dao.getById(id)!!

        val changed = dao.updateDetails(id, "INV-002", "Other", 275_000, dueDateEpochDay = 20_500, nowMillis = 5)

        assertEquals(0, changed)
        assertEquals(before, dao.getById(id))
    }

    @Test
    fun updatingAMissingInvoiceChangesNoRows() = runTest {
        assertEquals(0, dao.updateDetails(42, "INV-042", "Nobody", 100, 20_000, nowMillis = 5))
    }

    @Test
    fun listIsOrderedByDueDateThenIdAndSumsPaymentsInsideAndOutsideTheWindow() = runTest {
        val late = dao.insert(invoice(number = "INV-003", dueDateEpochDay = 20_010))
        val earlyA = dao.insert(invoice(number = "INV-001", dueDateEpochDay = 20_000))
        val earlyB = dao.insert(invoice(number = "INV-002", dueDateEpochDay = 20_000))
        dao.pay(earlyB, 100_000, "before-window", nowMillis = 99)
        dao.pay(earlyB, 50_000, "window-start", nowMillis = 100)
        dao.pay(late, 7, "window-end", nowMillis = 200) // the window is [100, 200)

        val rows = dao.observeList(fromMillis = 100, untilMillis = 200).first()

        assertEquals(listOf(earlyA, earlyB, late), rows.map { it.id })
        assertEquals(listOf(0L, 150_000L, 7L), rows.map { it.paidCentavos })
        assertEquals(listOf(0L, 50_000L, 0L), rows.map { it.paidInWindowCentavos })
    }

    private fun invoice(
        number: String = "INV-001",
        client: String = "Sample Studio",
        amount: Long = 250_000,
        dueDateEpochDay: Long = 20_000,
    ) = InvoiceEntity(
        uid = "uid-$number",
        invoiceNumber = number,
        clientName = client,
        amountCentavos = amount,
        dueDateEpochDay = dueDateEpochDay,
        updatedAtEpochMillis = 1,
    )

    /** [amount] null settles the balance (Mark Paid). */
    private suspend fun InvoiceDao.pay(invoiceId: Long, amount: Long?, requestId: String, nowMillis: Long): PaymentWrite =
        recordPayment(
            PaymentEntity(
                uid = "uid-$requestId",
                invoiceId = invoiceId,
                amountCentavos = amount ?: 0,
                recordedAtEpochMillis = nowMillis,
                requestId = requestId,
            ),
            settleBalance = amount == null,
        )
}
