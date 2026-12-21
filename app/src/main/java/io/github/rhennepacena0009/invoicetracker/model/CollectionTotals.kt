package io.github.rhennepacena0009.invoicetracker.model

import java.math.BigInteger
import java.time.LocalDate

/**
 * The money picture across every invoice, whatever the list is filtered to. Void invoices owe nothing.
 *
 * Overdue is a part of outstanding, not an extra amount. Sums are [BigInteger] so that adding up
 * many large amounts stays exact and can't overflow.
 */
data class CollectionTotals(
    val outstandingCentavos: BigInteger,
    val outstandingCount: Int,
    val overdueCentavos: BigInteger,
    val overdueCount: Int,
    val collectedThisMonthCentavos: BigInteger,
) {
    companion object {
        fun of(invoices: List<InvoiceSummary>, today: LocalDate): CollectionTotals {
            var outstanding = BigInteger.ZERO
            var outstandingCount = 0
            var overdue = BigInteger.ZERO
            var overdueCount = 0
            var collected = BigInteger.ZERO
            for (invoice in invoices) {
                collected += BigInteger.valueOf(invoice.collectedInMonthCentavos)
                if (invoice.isPaid || invoice.isVoid) continue
                val balance = BigInteger.valueOf(invoice.balanceCentavos)
                outstanding += balance
                outstandingCount++
                if (invoice.statusOn(today) == PaymentStatus.Overdue) {
                    overdue += balance
                    overdueCount++
                }
            }
            return CollectionTotals(outstanding, outstandingCount, overdue, overdueCount, collected)
        }
    }
}
