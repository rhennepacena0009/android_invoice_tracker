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
}

@Dao
abstract class InvoiceDao {

    /**
     * Every invoice with what has been paid, and what was paid in [fromMillis, untilMillis).
     * One query, so the rows and the totals built from them always come from the same snapshot.
     * Each sum covers one invoice's payments, which never exceed its amount, so it can't overflow.
     * Deterministic order: due date first, then creation order.
     */
    @Query(
        """
        SELECT i.id, i.invoiceNumber, i.clientName, i.amountCentavos, i.dueDateEpochDay,
               COALESCE(p.paid, 0) AS paidCentavos,
               COALESCE(p.paidInWindow, 0) AS paidInWindowCentavos
        FROM invoices AS i
        LEFT JOIN (
            SELECT invoiceId,
                   SUM(amountCentavos) AS paid,
                   SUM(CASE WHEN recordedAtEpochMillis >= :fromMillis AND recordedAtEpochMillis < :untilMillis
                            THEN amountCentavos ELSE 0 END) AS paidInWindow
            FROM payments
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
     * Updates only the user-editable fields, and only while no payment exists. The check is part of
     * the statement itself, so an editor opened before a payment can't save after it.
     * @return 1 if the invoice was updated, 0 if it has payments or is missing.
     */
    @Query(
        """
        UPDATE invoices
        SET invoiceNumber = :invoiceNumber, clientName = :clientName,
            amountCentavos = :amountCentavos, dueDateEpochDay = :dueDateEpochDay
        WHERE id = :id AND NOT EXISTS (SELECT 1 FROM payments WHERE invoiceId = :id)
        """,
    )
    abstract suspend fun updateDetails(
        id: Long,
        invoiceNumber: String,
        clientName: String,
        amountCentavos: Long,
        dueDateEpochDay: Long,
    ): Int

    @Query("SELECT amountCentavos FROM invoices WHERE id = :id")
    protected abstract suspend fun amountOf(id: Long): Long?

    @Query("SELECT COALESCE(SUM(amountCentavos), 0) FROM payments WHERE invoiceId = :invoiceId")
    protected abstract suspend fun paidOn(invoiceId: Long): Long

    @Query("SELECT * FROM payments WHERE requestId = :requestId")
    protected abstract suspend fun paymentFor(requestId: String): PaymentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertPayment(payment: PaymentEntity): Long

    /**
     * Checks the balance and inserts the payment in one write transaction, so two writers (a double
     * tap, two screens, a stale editor) can never both pass the check and overpay together.
     *
     * @param amountCentavos the amount to record, or null to record exactly what is still owed (Mark Paid).
     */
    @Transaction
    open suspend fun recordPayment(
        invoiceId: Long,
        amountCentavos: Long?,
        requestId: String,
        nowMillis: Long,
    ): PaymentWrite {
        paymentFor(requestId)?.let { return PaymentWrite.AlreadyRecorded(it.id, it.amountCentavos) }
        val total = amountOf(invoiceId) ?: return PaymentWrite.InvoiceMissing
        val balance = total - paidOn(invoiceId)
        if (balance <= 0) return PaymentWrite.FullyPaid
        val amount = amountCentavos ?: balance
        if (amount <= 0) return PaymentWrite.InvalidAmount
        if (amount > balance) return PaymentWrite.ExceedsBalance(balance)
        val id = insertPayment(
            PaymentEntity(invoiceId = invoiceId, amountCentavos = amount, recordedAtEpochMillis = nowMillis, requestId = requestId),
        )
        return PaymentWrite.Recorded(id, amount)
    }
}
