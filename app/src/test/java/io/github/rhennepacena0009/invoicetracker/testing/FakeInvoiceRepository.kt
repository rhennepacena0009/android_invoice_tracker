package io.github.rhennepacena0009.invoicetracker.testing

import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.model.Payment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * In-memory repository that follows the same rules as the Room one (normalized unique numbers,
 * payments only up to the balance, any payment locks the details, one payment per request ID),
 * plus switches to simulate storage failures. Its time zone is UTC.
 */
class FakeInvoiceRepository(
    private val now: Instant = Instant.parse("2026-12-19T03:00:00Z"),
) : InvoiceRepository {

    private val invoices = MutableStateFlow<Map<Long, Invoice>>(emptyMap())
    private val requests = mutableMapOf<String, Payment>()
    private var nextId = 1L
    private var nextPaymentId = 1L

    /** Makes the next observation attempt throw, as an unreadable database would. */
    var failObserve = false

    /** Makes writes throw until reset. */
    var failWrites = false

    /** When set, writes suspend until it completes, so tests can see the "saving" state. */
    var writeGate: CompletableDeferred<Unit>? = null

    var writeCount = 0
        private set

    /** Every request ID a payment write was attempted with, in order. */
    val paymentRequestIds = mutableListOf<String>()

    fun seed(vararg seeded: Invoice) {
        invoices.update { current -> current + seeded.associateBy { it.id } }
        nextId = maxOf(nextId, (seeded.maxOfOrNull { it.id } ?: 0) + 1)
        nextPaymentId = maxOf(nextPaymentId, (seeded.flatMap { it.payments }.maxOfOrNull { it.id } ?: 0) + 1)
    }

    fun stored(id: Long): Invoice? = invoices.value[id]

    override fun observeInvoices(month: YearMonth): Flow<List<InvoiceSummary>> = flow {
        if (failObserve) throw IOException("simulated read failure")
        invoices.map { map ->
            map.values.sortedWith(compareBy({ it.dueDate }, { it.id })).map { invoice ->
                InvoiceSummary(
                    invoice.id, invoice.invoiceNumber, invoice.clientName, invoice.amountCentavos, invoice.dueDate,
                    paidCentavos = invoice.paidCentavos,
                    collectedInMonthCentavos = invoice.payments
                        .filter { YearMonth.from(it.recordedAt.atZone(ZoneOffset.UTC)) == month }
                        .sumOf { it.amountCentavos },
                )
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
            it + (id to Invoice(id, number, input.clientName.trim(), input.amountCentavos, input.dueDate))
        }
        SaveResult.Saved(id)
    }

    override suspend fun update(id: Long, input: InvoiceInput): SaveResult = write {
        val existing = invoices.value[id] ?: return@write SaveResult.NotFound
        if (existing.isLocked) return@write SaveResult.Locked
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

    override suspend fun recordPayment(invoiceId: Long, amountCentavos: Long, requestId: String): PaymentResult =
        pay(invoiceId, amountCentavos, requestId)

    override suspend fun markPaid(invoiceId: Long, requestId: String): PaymentResult = pay(invoiceId, null, requestId)

    private suspend fun pay(invoiceId: Long, amount: Long?, requestId: String): PaymentResult = write {
        paymentRequestIds += requestId
        requests[requestId]?.let { return@write PaymentResult.Recorded(it.id, it.amountCentavos, repeated = true) }
        val existing = invoices.value[invoiceId] ?: return@write PaymentResult.NotFound
        val balance = existing.balanceCentavos
        if (balance <= 0) return@write PaymentResult.AlreadyPaid
        val paid = amount ?: balance
        if (paid <= 0) return@write PaymentResult.InvalidAmount
        if (paid > balance) return@write PaymentResult.ExceedsBalance(balance)
        val payment = Payment(nextPaymentId++, paid, now)
        requests[requestId] = payment
        invoices.update { it + (invoiceId to existing.copy(payments = existing.payments + payment)) }
        PaymentResult.Recorded(payment.id, paid)
    }

    private suspend fun <T> write(block: () -> T): T {
        writeGate?.await()
        if (failWrites) throw IOException("simulated write failure")
        writeCount++
        return block()
    }
}
