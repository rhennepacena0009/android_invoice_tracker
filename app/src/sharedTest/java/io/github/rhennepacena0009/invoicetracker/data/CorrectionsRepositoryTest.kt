package io.github.rhennepacena0009.invoicetracker.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.ReversalResult
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.data.repository.VoidResult
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.PaymentDetails
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import io.github.rhennepacena0009.invoicetracker.model.PaymentReversal
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.model.VoidInfo
import io.github.rhennepacena0009.invoicetracker.model.statusOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** Payment details, reversals and voiding, on a real SQLite database. */
@RunWith(AndroidJUnit4::class)
class CorrectionsRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = MutableClock(Instant.parse("2026-12-19T03:00:00Z"))
    private val month = YearMonth.of(2026, 12)
    private lateinit var db: InvoiceDatabase
    private lateinit var repository: RoomInvoiceRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, InvoiceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomInvoiceRepository(db.invoiceDao(), clock) { ZoneOffset.UTC }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun paymentDetailsAreStoredTrimmedAndBlankOnesAsNothing() = runTest {
        val id = create()
        repository.recordPayment(id, 1_000, PaymentDetails(PaymentMethod.GCash, "  REF-123 ", "  first half  "))
        repository.recordPayment(id, 2_000, PaymentDetails(reference = "   ", note = ""))
        repository.recordPayment(id, 3_000, PaymentDetails(note = "x".repeat(500)))

        val payments = repository.getInvoice(id)!!.payments
        assertEquals(PaymentMethod.GCash, payments[0].method)
        assertEquals("REF-123", payments[0].reference)
        assertEquals("first half", payments[0].note)
        assertNull(payments[1].method)
        assertNull(payments[1].reference)
        assertNull(payments[1].note)
        assertEquals(PaymentDetails.MaxNoteLength, payments[2].note!!.length)
    }

    @Test
    fun aReversedPaymentStaysInTheHistoryButCountsForNothing() = runTest {
        val id = create(amount = 10_000)
        repository.recordPayment(id, 4_000)
        val second = (repository.recordPayment(id, 6_000) as PaymentResult.Recorded).paymentId
        assertTrue(repository.getInvoice(id)!!.isPaid)

        clock.instant = clock.instant.plus(Duration.ofHours(2))
        assertEquals(ReversalResult.Reversed, repository.reversePayment(second, "  Wrong invoice  "))

        val invoice = repository.getInvoice(id)!!
        assertEquals(2, invoice.payments.size)
        assertEquals(PaymentReversal(clock.instant, "Wrong invoice"), invoice.payments[1].reversal)
        assertEquals(4_000L, invoice.paidCentavos)
        assertEquals(6_000L, invoice.balanceCentavos)
        assertEquals(PaymentStatus.PartiallyPaid, invoice.statusOn(LocalDate.of(2026, 12, 19)))

        val row = repository.observeInvoices(month).first().single()
        assertEquals(4_000L, row.paidCentavos)
        assertEquals(4_000L, row.collectedInMonthCentavos) // a reversed payment isn't collected either

        // The freed balance can be paid again, exactly.
        assertEquals(PaymentResult.ExceedsBalance(6_000), repository.recordPayment(id, 6_001))
        assertEquals(PaymentResult.Recorded(3, 6_000), repository.markPaid(id))
    }

    @Test
    fun aPaymentIsReversedOnceAndARepeatedRequestChangesNothing() = runTest {
        val id = create()
        val payment = (repository.recordPayment(id, 1_000) as PaymentResult.Recorded).paymentId

        assertEquals(ReversalResult.Reversed, repository.reversePayment(payment, "Typo", requestId = "dialog-1"))
        assertEquals(ReversalResult.AlreadyReversed, repository.reversePayment(payment, "Typo", requestId = "dialog-1"))
        assertEquals(ReversalResult.AlreadyReversed, repository.reversePayment(payment, "Again", requestId = "dialog-2"))
        assertEquals(ReversalResult.NotFound, repository.reversePayment(404, "Missing"))
        assertEquals(ReversalResult.ReasonRequired, repository.reversePayment(payment, "   "))

        assertEquals("Typo", repository.getInvoice(id)!!.payments.single().reversal!!.reason)
    }

    @Test
    fun reversingEveryPaymentUnlocksTheDetailsAgain() = runTest {
        val id = create()
        val payment = (repository.recordPayment(id, 1_000) as PaymentResult.Recorded).paymentId
        assertEquals(SaveResult.Locked, repository.update(id, input(amount = 9_999)))

        repository.reversePayment(payment, "Recorded on the wrong invoice")

        assertFalse(repository.getInvoice(id)!!.isLocked)
        assertEquals(SaveResult.Saved(id), repository.update(id, input(amount = 9_999)))
        assertEquals(9_999L, repository.getInvoice(id)!!.amountCentavos)
    }

    @Test
    fun anInvoiceWithAPaymentCanOnlyBeVoidedAfterTheReversal() = runTest {
        val id = create()
        val payment = (repository.recordPayment(id, 1_000) as PaymentResult.Recorded).paymentId

        assertEquals(VoidResult.HasPayments, repository.voidInvoice(id, "Cancelled order"))
        assertNull(repository.getInvoice(id)!!.voided)

        repository.reversePayment(payment, "Refunded")
        assertEquals(VoidResult.Voided, repository.voidInvoice(id, " Cancelled order "))
        assertEquals(VoidResult.AlreadyVoid, repository.voidInvoice(id, "Again"))
        assertEquals(VoidResult.NotFound, repository.voidInvoice(404, "Missing"))
        assertEquals(VoidResult.ReasonRequired, repository.voidInvoice(id, ""))

        assertEquals(VoidInfo(clock.instant, "Cancelled order"), repository.getInvoice(id)!!.voided)
    }

    @Test
    fun aVoidInvoiceTakesNoPaymentsNoEditsAndOwesNothing() = runTest {
        val id = create()
        repository.voidInvoice(id, "Duplicate")

        assertEquals(PaymentResult.InvoiceVoid, repository.recordPayment(id, 100))
        assertEquals(PaymentResult.InvoiceVoid, repository.markPaid(id))
        assertEquals(SaveResult.Locked, repository.update(id, input(amount = 1)))

        val invoice = repository.getInvoice(id)!!
        assertTrue(invoice.isVoid && invoice.isLocked && !invoice.canRecordPayment)
        assertEquals(0L, invoice.balanceCentavos)
        assertEquals(PaymentStatus.Void, invoice.statusOn(LocalDate.of(2030, 1, 1)))

        val row = repository.observeInvoices(month).first().single()
        assertTrue(row.isVoid)
        assertEquals(0L, row.balanceCentavos)
    }

    @Test
    fun aVoidInvoiceKeepsItsNumberSoItIsNeverReused() = runTest {
        val id = create(number = "INV-777")
        repository.voidInvoice(id, "Cancelled")

        assertEquals(SaveResult.DuplicateNumber, repository.create(input(number = "inv-777")))
    }

    private suspend fun create(number: String = "INV-001", amount: Long = 250_050): Long =
        (repository.create(input(number = number, amount = amount)) as SaveResult.Saved).id

    private fun input(number: String = "INV-001", amount: Long = 250_050) =
        InvoiceInput(number, "Sample Studio", amount, LocalDate.of(2027, 1, 15))
}
