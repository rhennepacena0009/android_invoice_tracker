package io.github.rhennepacena0009.invoicetracker.data.repository

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth
import java.util.UUID

/**
 * The only way the UI reads or writes invoices. The database is the source of truth: callers
 * observe flows and never keep their own copy of invoice data.
 *
 * Write functions return expected outcomes as results; unexpected storage failures are thrown.
 */
interface InvoiceRepository {
    /**
     * Every invoice, in due-date order. Each row's collected amount covers payments recorded during
     * [month] in the device's time zone. Re-emits after every successful write.
     */
    fun observeInvoices(month: YearMonth): Flow<List<InvoiceSummary>>
    fun observeInvoice(id: Long): Flow<Invoice?>
    suspend fun getInvoice(id: Long): Invoice?
    suspend fun create(input: InvoiceInput): SaveResult

    /** Rejected with [SaveResult.Locked] once any payment has been recorded. */
    suspend fun update(id: Long, input: InvoiceInput): SaveResult

    /**
     * Records a payment of [amountCentavos], which must be positive and at most the remaining balance.
     * [requestId] names the user action: repeating a call with the same ID never stores a second payment.
     */
    suspend fun recordPayment(invoiceId: Long, amountCentavos: Long, requestId: String = newRequestId()): PaymentResult

    /** Mark Paid: records exactly the remaining balance, once. */
    suspend fun markPaid(invoiceId: Long, requestId: String = newRequestId()): PaymentResult

    companion object {
        fun newRequestId(): String = UUID.randomUUID().toString()
    }
}

sealed interface SaveResult {
    data class Saved(val id: Long) : SaveResult
    data object DuplicateNumber : SaveResult

    /** The invoice has recorded payments, so its details are read-only; nothing was written. */
    data object Locked : SaveResult
    data object NotFound : SaveResult
}

sealed interface PaymentResult {
    /** [repeated] is true when this request had already been stored by an earlier attempt. */
    data class Recorded(val paymentId: Long, val amountCentavos: Long, val repeated: Boolean = false) : PaymentResult

    /** Nothing is owed any more; nothing was written. */
    data object AlreadyPaid : PaymentResult

    /** More than the remaining balance; nothing was written. */
    data class ExceedsBalance(val balanceCentavos: Long) : PaymentResult
    data object InvalidAmount : PaymentResult
    data object NotFound : PaymentResult
}
