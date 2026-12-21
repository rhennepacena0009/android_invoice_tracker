package io.github.rhennepacena0009.invoicetracker.model

import java.time.LocalDate

/** Overdue is worked out from today's date, never stored: it is an unpaid invoice past its due date. */
enum class PaymentStatus { Unpaid, Overdue, Paid }

fun Invoice.statusOn(today: LocalDate): PaymentStatus = paymentStatus(isPaid, dueDate, today)

fun InvoiceSummary.statusOn(today: LocalDate): PaymentStatus = paymentStatus(isPaid, dueDate, today)

private fun paymentStatus(isPaid: Boolean, dueDate: LocalDate, today: LocalDate) = when {
    isPaid -> PaymentStatus.Paid
    dueDate.isBefore(today) -> PaymentStatus.Overdue
    else -> PaymentStatus.Unpaid // including invoices due today
}
