package io.github.rhennepacena0009.invoicetracker.data.repository

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.model.PaymentDetails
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

    /** Rejected with [SaveResult.Locked] while an active payment exists, or once the invoice is void. */
    suspend fun update(id: Long, input: InvoiceInput): SaveResult

    /**
     * Records a payment of [amountCentavos], which must be positive and at most the remaining balance.
     * [requestId] names the user action: repeating a call with the same ID never stores a second payment.
     */
    suspend fun recordPayment(
        invoiceId: Long,
        amountCentavos: Long,
        details: PaymentDetails = PaymentDetails(),
        requestId: String = newRequestId(),
    ): PaymentResult

    /** Mark Paid: records exactly the remaining balance, once. */
    suspend fun markPaid(
        invoiceId: Long,
        details: PaymentDetails = PaymentDetails(),
        requestId: String = newRequestId(),
    ): PaymentResult

    /**
     * Marks a payment entered by mistake as reversed. It stays in the history, counts for nothing,
     * and can't be reversed again. [reason] is required. Repeating [requestId] changes nothing.
     */
    suspend fun reversePayment(paymentId: Long, reason: String, requestId: String = newRequestId()): ReversalResult

    /** Voids an invoice with nothing paid on it, for good. [reason] is required. */
    suspend fun voidInvoice(invoiceId: Long, reason: String): VoidResult

    companion object {
        fun newRequestId(): String = UUID.randomUUID().toString()

        /** The identity a new record carries in backups. */
        fun newUid(): String = UUID.randomUUID().toString()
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

    /** The invoice is void; nothing was written. */
    data object InvoiceVoid : PaymentResult
}

sealed interface ReversalResult {
    data object Reversed : ReversalResult

    /** Already reversed, by this request or an earlier one; nothing new was written. */
    data object AlreadyReversed : ReversalResult
    data object NotFound : ReversalResult

    /** The reason was blank; nothing was written. */
    data object ReasonRequired : ReversalResult
}

sealed interface VoidResult {
    data object Voided : VoidResult
    data object AlreadyVoid : VoidResult

    /** Something is paid on it: reverse those payments first. Nothing was written. */
    data object HasPayments : VoidResult
    data object NotFound : VoidResult

    /** The reason was blank; nothing was written. */
    data object ReasonRequired : VoidResult
}
