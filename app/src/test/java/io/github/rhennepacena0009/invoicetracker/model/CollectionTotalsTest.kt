package io.github.rhennepacena0009.invoicetracker.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigInteger
import java.time.LocalDate

class CollectionTotalsTest {

    private val today = LocalDate.of(2027, 1, 16)

    @Test
    fun `overdue is the past-due part of outstanding, never an extra amount`() {
        val totals = CollectionTotals.of(
            listOf(
                summary(1, amount = 100_000, due = today.minusDays(1)), // overdue
                summary(2, amount = 30_000, due = today), // due today: unpaid, not overdue
                summary(3, amount = 20_000, due = today.minusDays(9), paid = 20_000), // paid: never overdue
            ),
            today,
        )

        assertEquals(BigInteger.valueOf(130_000), totals.outstandingCentavos)
        assertEquals(2, totals.outstandingCount)
        assertEquals(BigInteger.valueOf(100_000), totals.overdueCentavos)
        assertEquals(1, totals.overdueCount)
    }

    @Test
    fun `collected this month sums only the month's part of each invoice`() {
        val totals = CollectionTotals.of(
            listOf(
                summary(1, amount = 50_000, due = today, paid = 50_000, collectedInMonth = 50_000),
                summary(2, amount = 70_000, due = today, paid = 70_000, collectedInMonth = 0), // paid last month
            ),
            today,
        )

        assertEquals(BigInteger.valueOf(50_000), totals.collectedThisMonthCentavos)
        assertEquals(BigInteger.ZERO, totals.outstandingCentavos)
    }

    @Test
    fun `sums are exact beyond the range of Long`() {
        val totals = CollectionTotals.of(
            listOf(summary(1, Long.MAX_VALUE, today.minusDays(1)), summary(2, Long.MAX_VALUE, today.minusDays(1))),
            today,
        )

        val expected = BigInteger.valueOf(Long.MAX_VALUE).shiftLeft(1)
        assertEquals(expected, totals.outstandingCentavos)
        assertEquals(expected, totals.overdueCentavos)
    }

    @Test
    fun `no invoices adds up to zero`() {
        assertEquals(
            CollectionTotals(BigInteger.ZERO, 0, BigInteger.ZERO, 0, BigInteger.ZERO),
            CollectionTotals.of(emptyList(), today),
        )
    }

    private fun summary(id: Long, amount: Long, due: LocalDate, paid: Long = 0, collectedInMonth: Long = 0) =
        InvoiceSummary(id, "INV-$id", "Client $id", amount, due, paidCentavos = paid, collectedInMonthCentavos = collectedInMonth)

    @Test
    fun `a void invoice is neither outstanding nor overdue`() {
        val past = today.minusDays(30)
        val totals = CollectionTotals.of(
            listOf(summary(1, 10_000, past), summary(2, 20_000, past).copy(isVoid = true)),
            today,
        )

        assertEquals(BigInteger.valueOf(10_000), totals.outstandingCentavos)
        assertEquals(1, totals.outstandingCount)
        assertEquals(1, totals.overdueCount)
    }
}
