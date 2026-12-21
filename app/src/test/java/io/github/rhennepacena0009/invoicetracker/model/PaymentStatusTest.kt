package io.github.rhennepacena0009.invoicetracker.model

import io.github.rhennepacena0009.invoicetracker.model.PaymentReversal
import io.github.rhennepacena0009.invoicetracker.model.VoidInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class PaymentStatusTest {

    private val due = LocalDate.of(2027, 1, 15)
    private val dayBefore = due.minusDays(1)
    private val dayAfter = due.plusDays(1)

    private fun invoice(vararg paid: Long) = Invoice(
        id = 1, invoiceNumber = "INV-001", clientName = "Sample Studio", amountCentavos = 10_000, dueDate = due,
        payments = paid.mapIndexed { i, amount -> Payment(i + 1L, amount, Instant.EPOCH) },
    )

    @Test
    fun `nothing paid is unpaid up to and including the due date, then overdue`() {
        assertEquals(PaymentStatus.Unpaid, invoice().statusOn(dayBefore))
        assertEquals(PaymentStatus.Unpaid, invoice().statusOn(due))
        assertEquals(PaymentStatus.Overdue, invoice().statusOn(dayAfter))
    }

    @Test
    fun `partly paid stays partly paid until the due date passes, then is overdue`() {
        assertEquals(PaymentStatus.PartiallyPaid, invoice(1).statusOn(due))
        assertEquals(PaymentStatus.PartiallyPaid, invoice(4_000, 5_999).statusOn(due)) // one centavo short
        assertEquals(PaymentStatus.Overdue, invoice(4_000, 5_999).statusOn(dayAfter))
    }

    @Test
    fun `paid in full is paid, and never overdue`() {
        assertEquals(PaymentStatus.Paid, invoice(10_000).statusOn(dayBefore))
        assertEquals(PaymentStatus.Paid, invoice(4_000, 6_000).statusOn(dayAfter.plusYears(5)))
    }

    @Test
    fun `the list summary follows the same rules as the full invoice`() {
        val summary = InvoiceSummary(1, "INV-001", "Sample Studio", 10_000, due, paidCentavos = 9_999)
        assertEquals(PaymentStatus.PartiallyPaid, summary.statusOn(due))
        assertEquals(PaymentStatus.Overdue, summary.statusOn(dayAfter))
        assertEquals(PaymentStatus.Paid, summary.copy(paidCentavos = 10_000).statusOn(dayAfter))
    }

    @Test
    fun `void wins over every other status and owes nothing`() {
        val void = VoidInfo(Instant.EPOCH, "Duplicate")
        assertEquals(PaymentStatus.Void, invoice().copy(voided = void).statusOn(dayAfter))
        assertEquals(PaymentStatus.Void, invoice().copy(voided = void).statusOn(dayBefore))
        assertEquals(0L, invoice().copy(voided = void).balanceCentavos)
    }

    @Test
    fun `a reversed payment counts for nothing in status, paid and balance`() {
        val reversed = Payment(1, 10_000, Instant.EPOCH, reversal = PaymentReversal(Instant.EPOCH, "Typo"))
        val invoice = invoice().copy(payments = listOf(reversed))

        assertEquals(PaymentStatus.Unpaid, invoice.statusOn(due))
        assertEquals(0L, invoice.paidCentavos)
        assertEquals(10_000L, invoice.balanceCentavos)
        assertEquals(null, invoice.paidAt)
        assertEquals(false, invoice.isLocked)
    }
}
