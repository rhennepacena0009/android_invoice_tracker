package io.github.rhennepacena0009.invoicetracker.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** What [InvoiceDao.recordPayment] did. */
sealed interface PaymentWrite {
    data class Recorded(val paymentId: Long, val amountCentavos: Long) : PaymentWrite

    /** A payment with this request ID is already stored: this was a repeat of the same action. */
    data class AlreadyRecorded(val paymentId: Long, val amountCentavos: Long) : PaymentWrite

    /** Nothing is left to pay. */
    data object FullyPaid : PaymentWrite

    /** The amount is more than what is still owed; nothing was written. */
    data class ExceedsBalance(val balanceCentavos: Long) : PaymentWrite
    data object InvalidAmount : PaymentWrite
    data object InvoiceMissing : PaymentWrite
    data object InvoiceVoid : PaymentWrite
}

/** What [InvoiceDao.reversePayment] did. */
sealed interface ReversalWrite {
    data object Reversed : ReversalWrite

    /** This request, or an earlier one, already reversed the payment; nothing new was written. */
    data object AlreadyReversed : ReversalWrite
    data object PaymentMissing : ReversalWrite
}

/** What [InvoiceDao.voidInvoice] did. */
enum class VoidWrite { Voided, AlreadyVoid, HasPayments, InvoiceMissing }

/**
 * Every payment that hasn't been reversed. Every money query reads payments through this, so a
 * reversed payment can't count anywhere.
 */
private const val ACTIVE_PAYMENTS =
    "(SELECT p.* FROM payments AS p WHERE NOT EXISTS (SELECT 1 FROM payment_reversals AS r WHERE r.paymentId = p.id))"

@Dao
abstract class InvoiceDao {

    /**
     * Every invoice with what has been paid, and what was paid in [fromMillis, untilMillis).
     * One query, so the rows and the totals built from them always come from the same snapshot.
     * Each sum covers one invoice's active payments, which never exceed its amount, so it can't overflow.
     * Deterministic order: due date first, then creation order.
     */
    @Query(
        """
        SELECT i.id, i.invoiceNumber, i.clientName, i.amountCentavos, i.dueDateEpochDay,
               COALESCE(p.paid, 0) AS paidCentavos,
               COALESCE(p.paidInWindow, 0) AS paidInWindowCentavos,
               i.voidedAtEpochMillis IS NOT NULL AS isVoid
        FROM invoices AS i
        LEFT JOIN (
            SELECT invoiceId,
                   SUM(amountCentavos) AS paid,
                   SUM(CASE WHEN recordedAtEpochMillis >= :fromMillis AND recordedAtEpochMillis < :untilMillis
                            THEN amountCentavos ELSE 0 END) AS paidInWindow
            FROM $ACTIVE_PAYMENTS
            GROUP BY invoiceId
        ) AS p ON p.invoiceId = i.id
        ORDER BY i.dueDateEpochDay ASC, i.id ASC
        """,
    )
    abstract fun observeList(fromMillis: Long, untilMillis: Long): Flow<List<InvoiceListRow>>

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :id")
    abstract fun observeById(id: Long): Flow<InvoiceWithPayments?>

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :id")
    abstract suspend fun getById(id: Long): InvoiceWithPayments?

    /** Plain insert: a duplicate invoice number throws instead of overwriting another record. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(invoice: InvoiceEntity): Long

    /**
     * Updates only the user-editable fields, and only while the invoice isn't void and has no active
     * payment. The check is part of the statement itself, so an editor opened before a payment can't
     * save after it.
     * @return 1 if the invoice was updated, 0 if it is locked or missing.
     */
    @Query(
        """
        UPDATE invoices
        SET invoiceNumber = :invoiceNumber, clientName = :clientName,
            amountCentavos = :amountCentavos, dueDateEpochDay = :dueDateEpochDay,
            updatedAtEpochMillis = :nowMillis
        WHERE id = :id AND voidedAtEpochMillis IS NULL
          AND NOT EXISTS (SELECT 1 FROM $ACTIVE_PAYMENTS AS a WHERE a.invoiceId = :id)
        """,
    )
    abstract suspend fun updateDetails(
        id: Long,
        invoiceNumber: String,
        clientName: String,
        amountCentavos: Long,
        dueDateEpochDay: Long,
        nowMillis: Long,
    ): Int

    @Query("SELECT * FROM invoices WHERE id = :id")
    protected abstract suspend fun invoice(id: Long): InvoiceEntity?

    @Query("SELECT COALESCE(SUM(amountCentavos), 0) FROM $ACTIVE_PAYMENTS AS a WHERE a.invoiceId = :invoiceId")
    protected abstract suspend fun paidOn(invoiceId: Long): Long

    @Query("SELECT * FROM payments WHERE requestId = :requestId")
    protected abstract suspend fun paymentFor(requestId: String): PaymentEntity?

    @Query("SELECT EXISTS (SELECT 1 FROM payments WHERE id = :paymentId)")
    protected abstract suspend fun paymentExists(paymentId: Long): Boolean

    @Query("SELECT * FROM payment_reversals WHERE paymentId = :paymentId OR requestId = :requestId LIMIT 1")
    protected abstract suspend fun reversalOf(paymentId: Long, requestId: String): PaymentReversalEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertPayment(payment: PaymentEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertReversal(reversal: PaymentReversalEntity): Long

    /**
     * Checks the balance and inserts the payment in one write transaction, so two writers (a double
     * tap, two screens, a stale editor) can never both pass the check and overpay together.
     *
     * Records [payment]'s amount, which must be positive and at most the balance; with [settleBalance]
     * it records exactly what is still owed instead (Mark Paid), whatever [payment]'s amount says.
     */
    @Transaction
    open suspend fun recordPayment(payment: PaymentEntity, settleBalance: Boolean): PaymentWrite {
        paymentFor(payment.requestId)?.let { return PaymentWrite.AlreadyRecorded(it.id, it.amountCentavos) }
        val invoice = invoice(payment.invoiceId) ?: return PaymentWrite.InvoiceMissing
        if (invoice.voidedAtEpochMillis != null) return PaymentWrite.InvoiceVoid
        val balance = invoice.amountCentavos - paidOn(payment.invoiceId)
        if (balance <= 0) return PaymentWrite.FullyPaid
        val amount = if (settleBalance) balance else payment.amountCentavos
        if (amount <= 0) return PaymentWrite.InvalidAmount
        if (amount > balance) return PaymentWrite.ExceedsBalance(balance)
        val id = insertPayment(payment.copy(id = 0, amountCentavos = amount))
        return PaymentWrite.Recorded(id, amount)
    }

    /** Reverses one payment, once. A repeat of the same request, or of an earlier one, changes nothing. */
    @Transaction
    open suspend fun reversePayment(reversal: PaymentReversalEntity): ReversalWrite {
        if (reversalOf(reversal.paymentId, reversal.requestId) != null) return ReversalWrite.AlreadyReversed
        if (!paymentExists(reversal.paymentId)) return ReversalWrite.PaymentMissing
        insertReversal(reversal.copy(id = 0))
        return ReversalWrite.Reversed
    }

    @Query(
        """
        UPDATE invoices SET voidedAtEpochMillis = :nowMillis, voidReason = :reason, updatedAtEpochMillis = :nowMillis
        WHERE id = :id AND voidedAtEpochMillis IS NULL
          AND NOT EXISTS (SELECT 1 FROM $ACTIVE_PAYMENTS AS a WHERE a.invoiceId = :id)
        """,
    )
    protected abstract suspend fun markVoid(id: Long, reason: String, nowMillis: Long): Int

    /** Voids an invoice that has nothing paid on it. Final: there is no way back. */
    @Transaction
    open suspend fun voidInvoice(id: Long, reason: String, nowMillis: Long): VoidWrite {
        if (markVoid(id, reason, nowMillis) == 1) return VoidWrite.Voided
        val invoice = invoice(id) ?: return VoidWrite.InvoiceMissing
        return if (invoice.voidedAtEpochMillis != null) VoidWrite.AlreadyVoid else VoidWrite.HasPayments
    }

    @Query("SELECT * FROM invoices ORDER BY id")
    protected abstract suspend fun allInvoices(): List<InvoiceEntity>

    @Query("SELECT * FROM payments ORDER BY id")
    protected abstract suspend fun allPayments(): List<PaymentEntity>

    @Query("SELECT * FROM payment_reversals ORDER BY id")
    protected abstract suspend fun allReversals(): List<PaymentReversalEntity>

    /** Every row, from one consistent moment. */
    @Transaction
    open suspend fun snapshot(): DatabaseSnapshot = DatabaseSnapshot(allInvoices(), allPayments(), allReversals())

    @Query("SELECT COUNT(*) FROM invoices")
    abstract suspend fun invoiceCount(): Int

    @Query("DELETE FROM payment_reversals")
    protected abstract suspend fun deleteAllReversals()

    @Query("DELETE FROM payments")
    protected abstract suspend fun deleteAllPayments()

    @Query("DELETE FROM invoices")
    protected abstract suspend fun deleteAllInvoices()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertInvoices(invoices: List<InvoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertPayments(payments: List<PaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertReversals(reversals: List<PaymentReversalEntity>)

    /**
     * Replaces every stored row with [snapshot], keeping its IDs. One transaction: if any row is
     * rejected, nothing changes. The caller validates the snapshot first; the database's own
     * constraints are the last line.
     */
    @Transaction
    open suspend fun replaceAll(snapshot: DatabaseSnapshot) {
        deleteAllReversals()
        deleteAllPayments()
        deleteAllInvoices()
        insertInvoices(snapshot.invoices)
        insertPayments(snapshot.payments)
        insertReversals(snapshot.reversals)
    }
}
