package io.github.rhennepacena0009.invoicetracker.model

import java.time.Instant
import java.time.LocalDate

/**
 * A full invoice record with its payment history, as shown on the detail screen.
 *
 * Paid, balance and status are all worked out from [payments]; nothing about payment is stored on
 * the invoice itself. Payments can never add up to more than [amountCentavos].
 */
data class Invoice(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
    /** Oldest first. */
    val payments: List<Payment> = emptyList(),
) {
    /** addExact: a broken invariant fails loudly instead of wrapping into a wrong total. */
    val paidCentavos: Long = payments.fold(0L) { total, payment -> Math.addExact(total, payment.amountCentavos) }
    val balanceCentavos: Long get() = amountCentavos - paidCentavos
    val isPaid: Boolean get() = paidCentavos >= amountCentavos

    /** Any recorded payment locks the invoice's number, client, amount and due date. */
    val isLocked: Boolean get() = payments.isNotEmpty()

    /** When the last payment settled it, or null while anything is still owed. */
    val paidAt: Instant? get() = if (isPaid) payments.maxOfOrNull { it.recordedAt } else null
}

/** One recorded payment. Append-only: never edited or deleted. */
data class Payment(
    val id: Long,
    val amountCentavos: Long,
    val recordedAt: Instant,
)

/**
 * One row of the invoice list, with what has been paid so far.
 *
 * [collectedInMonthCentavos] is the part of [paidCentavos] recorded during the calendar month the
 * list was requested for, so "collected this month" comes from the same database snapshot as the rows.
 */
data class InvoiceSummary(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
    val paidCentavos: Long = 0,
    val collectedInMonthCentavos: Long = 0,
) {
    /** What is still owed. Never negative: payments can't exceed the invoice amount. */
    val balanceCentavos: Long get() = amountCentavos - paidCentavos
    val isPaid: Boolean get() = paidCentavos >= amountCentavos
}

/** Validated values for creating or editing an invoice. Never carries payment state. */
data class InvoiceInput(
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
)
