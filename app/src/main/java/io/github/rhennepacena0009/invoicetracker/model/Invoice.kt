package io.github.rhennepacena0009.invoicetracker.model

import java.time.Instant
import java.time.LocalDate

/** A full invoice record, as shown on the detail screen. */
data class Invoice(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
    val paidAt: Instant?,
) {
    val isPaid: Boolean get() = paidAt != null
}

/** One row of the invoice list. */
data class InvoiceSummary(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
    val isPaid: Boolean,
)

/** Validated values for creating or editing an invoice. Never carries payment state. */
data class InvoiceInput(
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
)
