package io.github.rhennepacena0009.invoicetracker.model

import java.time.LocalDate

/**
 * Worked out from recorded payments and today's date, never stored.
 *
 * Overdue wins over Unpaid and PartiallyPaid: anything still owed after the due date is overdue,
 * including an invoice that is partly paid. A paid invoice is never overdue.
 */
enum class PaymentStatus { Unpaid, PartiallyPaid, Overdue, Paid }

fun Invoice.statusOn(today: LocalDate): PaymentStatus = paymentStatus(amountCentavos, paidCentavos, dueDate, today)

fun InvoiceSummary.statusOn(today: LocalDate): PaymentStatus = paymentStatus(amountCentavos, paidCentavos, dueDate, today)

private fun paymentStatus(amount: Long, paid: Long, dueDate: LocalDate, today: LocalDate) = when {
    paid >= amount -> PaymentStatus.Paid
    dueDate.isBefore(today) -> PaymentStatus.Overdue
    paid > 0 -> PaymentStatus.PartiallyPaid
    else -> PaymentStatus.Unpaid // including invoices due today
}
