package io.github.rhennepacena0009.invoicetracker.data.repository

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import kotlinx.coroutines.flow.Flow

/**
 * The only way the UI reads or writes invoices. The database is the source of truth: callers
 * observe flows and never keep their own copy of invoice data.
 *
 * Write functions return expected outcomes as results; unexpected storage failures are thrown.
 */
interface InvoiceRepository {
    fun observeInvoices(): Flow<List<InvoiceSummary>>
    fun observeInvoice(id: Long): Flow<Invoice?>
    suspend fun getInvoice(id: Long): Invoice?
    suspend fun create(input: InvoiceInput): SaveResult
    suspend fun update(id: Long, input: InvoiceInput): SaveResult
    suspend fun markPaid(id: Long): MarkPaidResult
}

sealed interface SaveResult {
    data class Saved(val id: Long) : SaveResult
    data object DuplicateNumber : SaveResult

    /** Paid invoices are read-only, so the edit was not written. */
    data object AlreadyPaid : SaveResult
    data object NotFound : SaveResult
}

sealed interface MarkPaidResult {
    data object Recorded : MarkPaidResult
    data object AlreadyPaid : MarkPaidResult
    data object NotFound : MarkPaidResult
}
