package io.github.rhennepacena0009.invoicetracker.testing

import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.ReversalResult
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.data.repository.VoidResult
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.model.MaxReasonLength
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.PaymentDetails
import io.github.rhennepacena0009.invoicetracker.model.PaymentReversal
import io.github.rhennepacena0009.invoicetracker.model.VoidInfo
import io.github.rhennepacena0009.invoicetracker.model.cleaned
import java.io.IOException
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory repository that follows the same rules as the Room one (normalized unique numbers,
 * payments only up to the balance, an active payment or voiding locks the details, one payment
 * per request ID, reversals and voids as in Room),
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

    /** Every request ID a reversal was attempted with, in order. */
    val reversalRequestIds = mutableListOf<String>()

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
                    collectedInMonthCentavos = invoice.activePayments
                        .filter { YearMonth.from(it.recordedAt.atZone(ZoneOffset.UTC)) == month }
                        .sumOf { it.amountCentavos },
                    isVoid = invoice.isVoid,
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

    override suspend fun recordPayment(
        invoiceId: Long,
        amountCentavos: Long,
        details: PaymentDetails,
        requestId: String,
    ): PaymentResult = pay(invoiceId, amountCentavos, details, requestId)

    override suspend fun markPaid(invoiceId: Long, details: PaymentDetails, requestId: String): PaymentResult =
        pay(invoiceId, null, details, requestId)

    private suspend fun pay(invoiceId: Long, amount: Long?, details: PaymentDetails, requestId: String): PaymentResult = write {
        paymentRequestIds += requestId
        requests[requestId]?.let { return@write PaymentResult.Recorded(it.id, it.amountCentavos, repeated = true) }
        val existing = invoices.value[invoiceId] ?: return@write PaymentResult.NotFound
        if (existing.isVoid) return@write PaymentResult.InvoiceVoid
        val balance = existing.balanceCentavos
        if (balance <= 0) return@write PaymentResult.AlreadyPaid
        val paid = amount ?: balance
        if (paid <= 0) return@write PaymentResult.InvalidAmount
        if (paid > balance) return@write PaymentResult.ExceedsBalance(balance)
        val clean = details.normalized()
        val payment = Payment(nextPaymentId++, paid, now, clean.method, clean.reference, clean.note)
        requests[requestId] = payment
        invoices.update { it + (invoiceId to existing.copy(payments = existing.payments + payment)) }
        PaymentResult.Recorded(payment.id, paid)
    }

    override suspend fun reversePayment(paymentId: Long, reason: String, requestId: String): ReversalResult = write {
        reversalRequestIds += requestId
        val cleanReason = reason.cleaned(MaxReasonLength) ?: return@write ReversalResult.ReasonRequired
        val invoice = invoices.value.values.firstOrNull { invoice -> invoice.payments.any { it.id == paymentId } }
            ?: return@write ReversalResult.NotFound
        val payment = invoice.payments.first { it.id == paymentId }
        if (!payment.isActive) return@write ReversalResult.AlreadyReversed
        val reversed = payment.copy(reversal = PaymentReversal(now, cleanReason))
        invoices.update {
            it + (invoice.id to invoice.copy(payments = invoice.payments.map { p -> if (p.id == paymentId) reversed else p }))
        }
        ReversalResult.Reversed
    }

    override suspend fun voidInvoice(invoiceId: Long, reason: String): VoidResult = write {
        val cleanReason = reason.cleaned(MaxReasonLength) ?: return@write VoidResult.ReasonRequired
        val existing = invoices.value[invoiceId] ?: return@write VoidResult.NotFound
        when {
            existing.isVoid -> VoidResult.AlreadyVoid
            !existing.canVoid -> VoidResult.HasPayments
            else -> {
                invoices.update { it + (invoiceId to existing.copy(voided = VoidInfo(now, cleanReason))) }
                VoidResult.Voided
            }
        }
    }

    private suspend fun <T> write(block: () -> T): T {
        writeGate?.await()
        if (failWrites) throw IOException("simulated write failure")
        writeCount++
        return block()
    }
}
