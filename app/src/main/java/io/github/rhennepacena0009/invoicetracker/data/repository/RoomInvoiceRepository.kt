package io.github.rhennepacena0009.invoicetracker.data.repository

import android.database.sqlite.SQLiteConstraintException
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDao
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceListRow
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceWithPayments
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentReversalEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentWrite
import io.github.rhennepacena0009.invoicetracker.data.local.ReversalWrite
import io.github.rhennepacena0009.invoicetracker.data.local.VoidWrite
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.model.MaxReasonLength
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.PaymentDetails
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import io.github.rhennepacena0009.invoicetracker.model.PaymentReversal
import io.github.rhennepacena0009.invoicetracker.model.VoidInfo
import io.github.rhennepacena0009.invoicetracker.model.cleaned
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class RoomInvoiceRepository(
    private val dao: InvoiceDao,
    private val clock: Clock,
    private val newUid: () -> String = InvoiceRepository::newUid,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : InvoiceRepository {

    override fun observeInvoices(month: YearMonth): Flow<List<InvoiceSummary>> {
        val zone = zone()
        val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val until = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.observeList(from, until).map { rows -> rows.map { it.toSummary() } }
    }

    override fun observeInvoice(id: Long): Flow<Invoice?> =
        dao.observeById(id).map { it?.toModel() }

    override suspend fun getInvoice(id: Long): Invoice? = dao.getById(id)?.toModel()

    override suspend fun create(input: InvoiceInput): SaveResult = duplicateAsResult {
        val id = dao.insert(
            InvoiceEntity(
                uid = newUid(),
                invoiceNumber = InvoiceNumber.normalize(input.invoiceNumber),
                clientName = input.clientName.trim(),
                amountCentavos = input.amountCentavos,
                dueDateEpochDay = input.dueDate.toEpochDay(),
                updatedAtEpochMillis = clock.millis(),
            ),
        )
        SaveResult.Saved(id)
    }

    override suspend fun update(id: Long, input: InvoiceInput): SaveResult = duplicateAsResult {
        val changed = dao.updateDetails(
            id = id,
            invoiceNumber = InvoiceNumber.normalize(input.invoiceNumber),
            clientName = input.clientName.trim(),
            amountCentavos = input.amountCentavos,
            dueDateEpochDay = input.dueDate.toEpochDay(),
            nowMillis = clock.millis(),
        )
        when {
            changed == 1 -> SaveResult.Saved(id)
            // Nothing changed: find out why instead of guessing.
            dao.getById(id) == null -> SaveResult.NotFound
            else -> SaveResult.Locked
        }
    }

    override suspend fun recordPayment(
        invoiceId: Long,
        amountCentavos: Long,
        details: PaymentDetails,
        requestId: String,
    ): PaymentResult {
        // Checked here too, so a non-positive amount never reaches the database.
        if (amountCentavos <= 0) return PaymentResult.InvalidAmount
        return dao.recordPayment(paymentEntity(invoiceId, amountCentavos, details, requestId), settleBalance = false).toResult()
    }

    override suspend fun markPaid(invoiceId: Long, details: PaymentDetails, requestId: String): PaymentResult =
        dao.recordPayment(paymentEntity(invoiceId, amountCentavos = 0, details, requestId), settleBalance = true).toResult()

    override suspend fun reversePayment(paymentId: Long, reason: String, requestId: String): ReversalResult {
        val cleanReason = reason.cleaned(MaxReasonLength) ?: return ReversalResult.ReasonRequired
        val write = dao.reversePayment(
            PaymentReversalEntity(
                uid = newUid(),
                paymentId = paymentId,
                reversedAtEpochMillis = clock.millis(),
                reason = cleanReason,
                requestId = requestId,
            ),
        )
        return when (write) {
            ReversalWrite.Reversed -> ReversalResult.Reversed
            ReversalWrite.AlreadyReversed -> ReversalResult.AlreadyReversed
            ReversalWrite.PaymentMissing -> ReversalResult.NotFound
        }
    }

    override suspend fun voidInvoice(invoiceId: Long, reason: String): VoidResult {
        val cleanReason = reason.cleaned(MaxReasonLength) ?: return VoidResult.ReasonRequired
        return when (dao.voidInvoice(invoiceId, cleanReason, clock.millis())) {
            VoidWrite.Voided -> VoidResult.Voided
            VoidWrite.AlreadyVoid -> VoidResult.AlreadyVoid
            VoidWrite.HasPayments -> VoidResult.HasPayments
            VoidWrite.InvoiceMissing -> VoidResult.NotFound
        }
    }

    private fun paymentEntity(invoiceId: Long, amountCentavos: Long, details: PaymentDetails, requestId: String): PaymentEntity {
        val clean = details.normalized()
        return PaymentEntity(
            uid = newUid(),
            invoiceId = invoiceId,
            amountCentavos = amountCentavos,
            recordedAtEpochMillis = clock.millis(),
            requestId = requestId,
            method = clean.method?.code,
            reference = clean.reference,
            note = clean.note,
        )
    }

    /** Maps only the invoice-number uniqueness violation to a result; any other failure is rethrown. */
    private inline fun duplicateAsResult(write: () -> SaveResult): SaveResult =
        try {
            write()
        } catch (e: SQLiteConstraintException) {
            if (e.isInvoiceNumberConflict()) SaveResult.DuplicateNumber else throw e
        }

    private fun SQLiteConstraintException.isInvoiceNumberConflict(): Boolean =
        message.orEmpty().let { it.contains("UNIQUE", ignoreCase = true) && it.contains("invoices.invoiceNumber") }
}

private fun PaymentWrite.toResult(): PaymentResult = when (this) {
    is PaymentWrite.Recorded -> PaymentResult.Recorded(paymentId, amountCentavos)
    is PaymentWrite.AlreadyRecorded -> PaymentResult.Recorded(paymentId, amountCentavos, repeated = true)
    PaymentWrite.FullyPaid -> PaymentResult.AlreadyPaid
    is PaymentWrite.ExceedsBalance -> PaymentResult.ExceedsBalance(balanceCentavos)
    PaymentWrite.InvalidAmount -> PaymentResult.InvalidAmount
    PaymentWrite.InvoiceMissing -> PaymentResult.NotFound
    PaymentWrite.InvoiceVoid -> PaymentResult.InvoiceVoid
}

private fun InvoiceListRow.toSummary() = InvoiceSummary(
    id = id,
    invoiceNumber = invoiceNumber,
    clientName = clientName,
    amountCentavos = amountCentavos,
    dueDate = LocalDate.ofEpochDay(dueDateEpochDay),
    paidCentavos = paidCentavos,
    collectedInMonthCentavos = paidInWindowCentavos,
    isVoid = isVoid,
)

internal fun InvoiceWithPayments.toModel() = Invoice(
    id = invoice.id,
    invoiceNumber = invoice.invoiceNumber,
    clientName = invoice.clientName,
    amountCentavos = invoice.amountCentavos,
    dueDate = LocalDate.ofEpochDay(invoice.dueDateEpochDay),
    // Recording order; the ID breaks ties between payments recorded in the same millisecond.
    payments = payments
        .sortedWith(compareBy({ it.payment.recordedAtEpochMillis }, { it.payment.id }))
        .map { (payment, reversal) ->
            Payment(
                id = payment.id,
                amountCentavos = payment.amountCentavos,
                recordedAt = Instant.ofEpochMilli(payment.recordedAtEpochMillis),
                // A code from a newer version that this one doesn't know reads as Other.
                method = payment.method?.let { PaymentMethod.fromCode(it) ?: PaymentMethod.Other },
                reference = payment.reference,
                note = payment.note,
                reversal = reversal?.let { PaymentReversal(Instant.ofEpochMilli(it.reversedAtEpochMillis), it.reason) },
            )
        },
    voided = invoice.voidedAtEpochMillis?.let { VoidInfo(Instant.ofEpochMilli(it), invoice.voidReason.orEmpty()) },
)
