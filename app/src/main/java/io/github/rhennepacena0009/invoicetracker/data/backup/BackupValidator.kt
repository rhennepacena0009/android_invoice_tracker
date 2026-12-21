package io.github.rhennepacena0009.invoicetracker.data.backup

import io.github.rhennepacena0009.invoicetracker.data.local.DatabaseSnapshot
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import io.github.rhennepacena0009.invoicetracker.model.MaxReasonLength
import io.github.rhennepacena0009.invoicetracker.model.PaymentDetails
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod

/**
 * Checks a backup against every rule the app itself keeps, before anything is written. A file that
 * passes can't put the database into a state the app could never have produced: no overpaid
 * invoice, no payment on a void invoice, no orphan rows, no duplicate numbers or IDs.
 */
internal object BackupValidator {

    /** Null when [snapshot] is valid, otherwise what is wrong. Never contains invoice data. */
    fun problem(snapshot: DatabaseSnapshot): String? {
        val invoices = snapshot.invoices
        val payments = snapshot.payments
        val reversals = snapshot.reversals

        if (!invoices.all { it.id > 0 } || !payments.all { it.id > 0 } || !reversals.all { it.id > 0 }) return "id not positive"
        if (invoices.distinctBy { it.id }.size != invoices.size) return "duplicate invoice id"
        if (payments.distinctBy { it.id }.size != payments.size) return "duplicate payment id"
        if (reversals.distinctBy { it.id }.size != reversals.size) return "duplicate reversal id"

        val uids = invoices.map { it.uid } + payments.map { it.uid } + reversals.map { it.uid }
        if (uids.any { it.isBlank() }) return "blank uid"
        if (invoices.distinctBy { it.uid }.size != invoices.size) return "duplicate invoice uid"
        if (payments.distinctBy { it.uid }.size != payments.size) return "duplicate payment uid"
        if (reversals.distinctBy { it.uid }.size != reversals.size) return "duplicate reversal uid"

        for (invoice in invoices) {
            if (invoice.invoiceNumber.isEmpty() || InvoiceNumber.normalize(invoice.invoiceNumber) != invoice.invoiceNumber) {
                return "invoice number not normalized"
            }
            if (invoice.clientName.isEmpty() || invoice.clientName.trim() != invoice.clientName) return "bad client name"
            if (invoice.amountCentavos <= 0) return "invoice amount not positive"
            if (invoice.updatedAtEpochMillis < 0) return "bad updated time"
            if ((invoice.voidedAtEpochMillis == null) != (invoice.voidReason == null)) return "void time and reason disagree"
            if (invoice.voidReason != null && !invoice.voidReason.isValidReason()) return "bad void reason"
        }
        if (invoices.distinctBy { it.invoiceNumber }.size != invoices.size) return "duplicate invoice number"

        val invoicesById = invoices.associateBy { it.id }
        for (payment in payments) {
            if (payment.invoiceId !in invoicesById) return "payment without invoice"
            if (payment.amountCentavos <= 0) return "payment amount not positive"
            if (payment.requestId.isBlank()) return "blank request id"
            if (payment.method != null && PaymentMethod.fromCode(payment.method) == null) return "unknown payment method"
            if (!payment.reference.isValidOptional(PaymentDetails.MaxReferenceLength)) return "bad reference"
            if (!payment.note.isValidOptional(PaymentDetails.MaxNoteLength)) return "bad note"
        }
        if (payments.distinctBy { it.requestId }.size != payments.size) return "duplicate payment request id"

        val paymentIds = payments.mapTo(HashSet()) { it.id }
        for (reversal in reversals) {
            if (reversal.paymentId !in paymentIds) return "reversal without payment"
            if (reversal.requestId.isBlank()) return "blank reversal request id"
            if (!reversal.reason.isValidReason()) return "bad reversal reason"
        }
        if (reversals.distinctBy { it.paymentId }.size != reversals.size) return "payment reversed twice"
        if (reversals.distinctBy { it.requestId }.size != reversals.size) return "duplicate reversal request id"

        // Money: active payments never exceed the invoice, and a void invoice has none.
        val reversed = reversals.mapTo(HashSet()) { it.paymentId }
        val paid = HashMap<Long, Long>()
        for (payment in payments) {
            if (payment.id in reversed) continue
            val total = try {
                Math.addExact(paid[payment.invoiceId] ?: 0L, payment.amountCentavos)
            } catch (_: ArithmeticException) {
                return "payments overflow"
            }
            paid[payment.invoiceId] = total
        }
        for ((invoiceId, total) in paid) {
            val invoice = invoicesById.getValue(invoiceId)
            if (total > invoice.amountCentavos) return "invoice overpaid"
            if (invoice.voidedAtEpochMillis != null) return "void invoice has active payments"
        }
        return null
    }

    private fun String.isValidReason(): Boolean = isNotEmpty() && trim() == this && length <= MaxReasonLength

    private fun String?.isValidOptional(maxLength: Int): Boolean =
        this == null || (isNotEmpty() && trim() == this && length <= maxLength)
}
