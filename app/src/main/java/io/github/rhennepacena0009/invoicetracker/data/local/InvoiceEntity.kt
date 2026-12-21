package io.github.rhennepacena0009.invoicetracker.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * One stored invoice. Payment state is never stored here: it is worked out from [PaymentEntity] rows.
 *
 * - [id] is the record identity; the invoice number never is.
 * - [invoiceNumber] is stored already normalized, so the unique index enforces the normalization policy.
 * - [amountCentavos] is an exact PHP amount (1 peso = 100 centavos). It can't change once any payment exists.
 * - [dueDateEpochDay] is a calendar date ([java.time.LocalDate.toEpochDay]), not a time-zone-dependent instant.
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
)

/**
 * One recorded payment: append-only, never edited or deleted.
 *
 * - [amountCentavos] is positive, and all payments on an invoice add up to at most its amount. Both
 *   rules are checked inside the same transaction as the insert ([InvoiceDao.recordPayment]).
 * - [requestId] identifies the user action that recorded it. It is unique, so a repeated submission of
 *   the same action (a double tap, or a retry after an unclear failure) can never store a second payment.
 * - The foreign key keeps payments from pointing at an invoice that doesn't exist.
 */
@Entity(
    tableName = "payments",
    foreignKeys = [
        ForeignKey(
            entity = InvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index(value = ["invoiceId"]), Index(value = ["requestId"], unique = true)],
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val amountCentavos: Long,
    val recordedAtEpochMillis: Long,
    val requestId: String,
)

/** An invoice with its payment history, read in one transaction. */
data class InvoiceWithPayments(
    @Embedded val invoice: InvoiceEntity,
    @Relation(parentColumn = "id", entityColumn = "invoiceId")
    val payments: List<PaymentEntity>,
)

/** Only the columns the list needs, plus what has been paid. */
data class InvoiceListRow(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDateEpochDay: Long,
    val paidCentavos: Long,
    /** Paid within the requested time window (the current calendar month). */
    val paidInWindowCentavos: Long,
)
