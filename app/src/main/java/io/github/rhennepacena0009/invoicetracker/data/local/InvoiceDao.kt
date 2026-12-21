package io.github.rhennepacena0009.invoicetracker.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface InvoiceDao {

    /** Deterministic order: due date first, then creation order. */
    @Query(
        """
        SELECT id, invoiceNumber, clientName, amountCentavos, dueDateEpochDay,
               (paidAtEpochMillis IS NOT NULL) AS isPaid
        FROM invoices
        ORDER BY dueDateEpochDay ASC, id ASC
        """,
    )
    fun observeList(): Flow<List<InvoiceListRow>>

    @Query("SELECT * FROM invoices WHERE id = :id")
    fun observeById(id: Long): Flow<InvoiceEntity?>

    @Query("SELECT * FROM invoices WHERE id = :id")
    suspend fun getById(id: Long): InvoiceEntity?

    /** Plain insert: a duplicate invoice number throws instead of overwriting another record. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(invoice: InvoiceEntity): Long

    /**
     * Updates only the user-editable fields, and only while the invoice is unpaid. The paid check is
     * part of the statement itself, so an editor opened before payment can't save after it.
     * @return 1 if the invoice was updated, 0 if it is already paid or is missing.
     */
    @Query(
        """
        UPDATE invoices
        SET invoiceNumber = :invoiceNumber, clientName = :clientName,
            amountCentavos = :amountCentavos, dueDateEpochDay = :dueDateEpochDay
        WHERE id = :id AND paidAtEpochMillis IS NULL
        """,
    )
    suspend fun updateDetails(
        id: Long,
        invoiceNumber: String,
        clientName: String,
        amountCentavos: Long,
        dueDateEpochDay: Long,
    ): Int

    /**
     * Records payment once. Repeating it changes nothing, so the first timestamp is kept.
     * @return 1 if this call recorded the payment, 0 if the invoice was already paid or is missing.
     */
    @Query("UPDATE invoices SET paidAtEpochMillis = :nowMillis WHERE id = :id AND paidAtEpochMillis IS NULL")
    suspend fun markPaid(id: Long, nowMillis: Long): Int
}
