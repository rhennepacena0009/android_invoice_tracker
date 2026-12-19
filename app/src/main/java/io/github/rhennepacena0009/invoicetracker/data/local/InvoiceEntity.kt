package io.github.rhennepacena0009.invoicetracker.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One stored invoice.
 *
 * - [id] is the record identity; the invoice number never is.
 * - [invoiceNumber] is stored already normalized, so the unique index enforces the normalization policy.
 * - [amountCentavos] is an exact PHP amount (1 peso = 100 centavos).
 * - [dueDateEpochDay] is a calendar date ([java.time.LocalDate.toEpochDay]), not a time-zone-dependent instant.
 * - [paidAtEpochMillis] is null while unpaid; it is set once, when payment is recorded.
 */
@Entity(
    tableName = "invoices",
    indices = [Index(value = ["invoiceNumber"], unique = true)],
)
data class InvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDateEpochDay: Long,
    val paidAtEpochMillis: Long? = null,
)

/** Only the columns the list needs. */
data class InvoiceListRow(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDateEpochDay: Long,
    val isPaid: Boolean,
)
