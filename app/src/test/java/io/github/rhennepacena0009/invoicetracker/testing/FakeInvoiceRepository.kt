package io.github.rhennepacena0009.invoicetracker.testing

import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.MarkPaidResult
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.time.Instant

/**
 * In-memory repository that follows the same rules as the Room one (normalized unique numbers,
 * paid invoices can't be edited, Mark Paid only once), plus switches to simulate storage failures.
 */
class FakeInvoiceRepository(
    private val now: Instant = Instant.parse("2026-12-19T03:00:00Z"),
) : InvoiceRepository {

    private val invoices = MutableStateFlow<Map<Long, Invoice>>(emptyMap())
    private var nextId = 1L

    /** Makes the next observation attempt throw, as an unreadable database would. */
    var failObserve = false

    /** Makes writes throw until reset. */
    var failWrites = false

    /** When set, writes suspend until it completes, so tests can see the "saving" state. */
    var writeGate: CompletableDeferred<Unit>? = null

    var writeCount = 0
        private set

    fun seed(vararg seeded: Invoice) {
        invoices.update { current -> current + seeded.associateBy { it.id } }
        nextId = maxOf(nextId, (seeded.maxOfOrNull { it.id } ?: 0) + 1)
    }

    fun stored(id: Long): Invoice? = invoices.value[id]

    override fun observeInvoices(): Flow<List<InvoiceSummary>> = flow {
        if (failObserve) throw IOException("simulated read failure")
        invoices.map { map ->
            map.values.sortedWith(compareBy({ it.dueDate }, { it.id })).map {
                InvoiceSummary(it.id, it.invoiceNumber, it.clientName, it.amountCentavos, it.dueDate, it.isPaid)
            }
        }.collect { emit(it) }
    }

    override fun observeInvoice(id: Long): Flow<Invoice?> = invoices.map { it[id] }

    override suspend fun getInvoice(id: Long): Invoice? = invoices.value[id]

    override suspend fun create(input: InvoiceInput): SaveResult = write {
        val number = InvoiceNumber.normalize(input.invoiceNumber)
        if (invoices.value.values.any { it.invoiceNumber == number }) return@write SaveResult.DuplicateNumber
        val id = nextId++
        invoices.update {
            it + (id to Invoice(id, number, input.clientName.trim(), input.amountCentavos, input.dueDate, paidAt = null))
        }
        SaveResult.Saved(id)
    }

    override suspend fun update(id: Long, input: InvoiceInput): SaveResult = write {
        val existing = invoices.value[id] ?: return@write SaveResult.NotFound
        if (existing.isPaid) return@write SaveResult.AlreadyPaid
        val number = InvoiceNumber.normalize(input.invoiceNumber)
        if (invoices.value.values.any { it.id != id && it.invoiceNumber == number }) return@write SaveResult.DuplicateNumber
        invoices.update {
            it + (id to existing.copy(
                invoiceNumber = number,
                clientName = input.clientName.trim(),
                amountCentavos = input.amountCentavos,
                dueDate = input.dueDate,
            ))
        }
        SaveResult.Saved(id)
    }

    override suspend fun markPaid(id: Long): MarkPaidResult = write {
        val existing = invoices.value[id] ?: return@write MarkPaidResult.NotFound
        if (existing.isPaid) return@write MarkPaidResult.AlreadyPaid
        invoices.update { it + (id to existing.copy(paidAt = now)) }
        MarkPaidResult.Recorded
    }

    private suspend fun <T> write(block: () -> T): T {
        writeGate?.await()
        if (failWrites) throw IOException("simulated write failure")
        writeCount++
        return block()
    }
}
