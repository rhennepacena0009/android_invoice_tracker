package io.github.rhennepacena0009.invoicetracker.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * One stored invoice. Payment state is never stored here: it is worked out from [PaymentEntity] rows.
 *
 * - [id] is the record identity on this phone; the invoice number never is.
 * - [uid] is the identity that travels with the record in backups, so a record can be recognized on
 *   another phone. Opaque text; the default exists only for the v2 → v3 column add.
 * - [invoiceNumber] is stored already normalized, so the unique index enforces the normalization policy.
 *   A voided invoice keeps its number, so the number is never reused.
 * - [amountCentavos] is an exact PHP amount (1 peso = 100 centavos). It can't change while an active
 *   payment exists.
 * - [dueDateEpochDay] is a calendar date ([java.time.LocalDate.toEpochDay]), not a time-zone-dependent instant.
 * - [updatedAtEpochMillis] is when the invoice itself last changed (created, edited, voided); 0 means
 *   unknown (invoices from before v3).
 * - [voidedAtEpochMillis] and [voidReason] are set together, once, and never cleared.
 */
@Entity(
    tableName = "invoices",
    indices = [Index(value = ["invoiceNumber"], unique = true), Index(value = ["uid"], unique = true)],
)
data class InvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(defaultValue = "''") val uid: String,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDateEpochDay: Long,
    @ColumnInfo(defaultValue = "0") val updatedAtEpochMillis: Long,
    val voidedAtEpochMillis: Long? = null,
    val voidReason: String? = null,
)

/**
 * One recorded payment: append-only, never edited or deleted. A mistake is corrected with a
 * [PaymentReversalEntity], which leaves this row in place.
 *
 * - [amountCentavos] is positive, and the active payments on an invoice add up to at most its amount.
 *   Both rules are checked inside the same transaction as the insert ([InvoiceDao.recordPayment]).
 * - [requestId] identifies the user action that recorded it. It is unique, so a repeated submission of
 *   the same action (a double tap, or a retry after an unclear failure) can never store a second payment.
 * - [uid] travels with the record in backups, like [InvoiceEntity.uid].
 * - [method] is a [io.github.rhennepacena0009.invoicetracker.model.PaymentMethod.code]; it, [reference]
 *   and [note] are optional and null for payments recorded before v3.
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
    indices = [
        Index(value = ["invoiceId"]),
        Index(value = ["requestId"], unique = true),
        Index(value = ["uid"], unique = true),
    ],
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(defaultValue = "''") val uid: String,
    val invoiceId: Long,
    val amountCentavos: Long,
    val recordedAtEpochMillis: Long,
    val requestId: String,
    val method: String? = null,
    val reference: String? = null,
    val note: String? = null,
)

/**
 * Marks one payment as entered by mistake. Append-only like payments: a payment is reversed at most
 * once (unique [paymentId]), and a reversal is never undone. A reversed payment counts for nothing.
 */
@Entity(
    tableName = "payment_reversals",
    foreignKeys = [
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["paymentId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["paymentId"], unique = true),
        Index(value = ["requestId"], unique = true),
        Index(value = ["uid"], unique = true),
    ],
)
data class PaymentReversalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val paymentId: Long,
    val reversedAtEpochMillis: Long,
    val reason: String,
    val requestId: String,
)

/** A payment with its reversal, if it has one. */
data class PaymentWithReversal(
    @Embedded val payment: PaymentEntity,
    @Relation(parentColumn = "id", entityColumn = "paymentId")
    val reversal: PaymentReversalEntity?,
)

/** An invoice with its payment history, read in one transaction. */
data class InvoiceWithPayments(
    @Embedded val invoice: InvoiceEntity,
    @Relation(entity = PaymentEntity::class, parentColumn = "id", entityColumn = "invoiceId")
    val payments: List<PaymentWithReversal>,
)

/** Only the columns the list needs, plus what has been paid (reversed payments excluded). */
data class InvoiceListRow(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDateEpochDay: Long,
    val paidCentavos: Long,
    /** Paid within the requested time window (the current calendar month). */
    val paidInWindowCentavos: Long,
    val isVoid: Boolean,
)

/** Every stored row, read in one transaction: what a backup contains. */
data class DatabaseSnapshot(
    val invoices: List<InvoiceEntity>,
    val payments: List<PaymentEntity>,
    val reversals: List<PaymentReversalEntity>,
)
