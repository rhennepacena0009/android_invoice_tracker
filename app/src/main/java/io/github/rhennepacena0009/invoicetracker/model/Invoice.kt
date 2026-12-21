package io.github.rhennepacena0009.invoicetracker.model

import java.time.Instant
import java.time.LocalDate

/**
 * A full invoice record with its payment history, as shown on the detail screen.
 *
 * Paid, balance and status are all worked out from [payments]; nothing about payment is stored on
 * the invoice itself. Reversed payments stay in the history but count for nothing. Active payments
 * can never add up to more than [amountCentavos].
 */
data class Invoice(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
    /** Oldest first, reversed ones included. */
    val payments: List<Payment> = emptyList(),
    /** Set once the invoice is voided; voiding is final. */
    val voided: VoidInfo? = null,
) {
    val activePayments: List<Payment> get() = payments.filter { it.isActive }

    /** addExact: a broken invariant fails loudly instead of wrapping into a wrong total. */
    val paidCentavos: Long = payments.fold(0L) { total, payment ->
        if (payment.isActive) Math.addExact(total, payment.amountCentavos) else total
    }

    val isVoid: Boolean get() = voided != null

    /** What is still owed. A void invoice owes nothing. */
    val balanceCentavos: Long get() = if (isVoid) 0 else amountCentavos - paidCentavos
    val isPaid: Boolean get() = paidCentavos >= amountCentavos

    /** Payments can be recorded only while something is owed on an invoice that isn't void. */
    val canRecordPayment: Boolean get() = !isVoid && !isPaid

    /** Only an invoice with nothing paid on it can be voided: reverse its payments first. */
    val canVoid: Boolean get() = !isVoid && paidCentavos == 0L

    /** An active payment or voiding locks the invoice's number, client, amount and due date. */
    val isLocked: Boolean get() = isVoid || paidCentavos > 0

    /** When the last active payment settled it, or null while anything is still owed. */
    val paidAt: Instant? get() = if (isPaid) activePayments.maxOfOrNull { it.recordedAt } else null
}

/**
 * One recorded payment. Append-only: never edited or deleted. A payment entered by mistake gets a
 * [reversal] instead, which keeps it in the history and takes it out of every total.
 */
data class Payment(
    val id: Long,
    val amountCentavos: Long,
    val recordedAt: Instant,
    val method: PaymentMethod? = null,
    val reference: String? = null,
    val note: String? = null,
    val reversal: PaymentReversal? = null,
) {
    val isActive: Boolean get() = reversal == null
}

data class PaymentReversal(val reversedAt: Instant, val reason: String)

data class VoidInfo(val voidedAt: Instant, val reason: String)

/**
 * How a payment was made. [code] is what is stored and written to backups, so renaming an entry
 * never changes saved data.
 */
enum class PaymentMethod(val code: String) {
    Cash("cash"),
    GCash("gcash"),
    Maya("maya"),
    BankTransfer("bank"),
    Cheque("cheque"),
    Other("other"),
    ;

    companion object {
        fun fromCode(code: String?): PaymentMethod? = code?.let { value -> entries.firstOrNull { it.code == value } }
    }
}

/** Optional facts about a payment, entered with it. */
data class PaymentDetails(
    val method: PaymentMethod? = null,
    val reference: String? = null,
    val note: String? = null,
) {
    /** Trimmed, with blank text turned into null and lengths capped. */
    fun normalized(): PaymentDetails = PaymentDetails(
        method = method,
        reference = reference.cleaned(MaxReferenceLength),
        note = note.cleaned(MaxNoteLength),
    )

    companion object {
        const val MaxReferenceLength = 60
        const val MaxNoteLength = 200
    }
}

/** The longest reason accepted for a reversal or a void. */
const val MaxReasonLength = 200

/** Trimmed and capped; null when blank. */
fun String?.cleaned(maxLength: Int): String? = this?.trim()?.take(maxLength)?.trimEnd()?.takeIf { it.isNotEmpty() }

/**
 * One row of the invoice list, with what has been paid so far (reversed payments excluded).
 *
 * [collectedInMonthCentavos] is the part of [paidCentavos] recorded during the calendar month the
 * list was requested for, so "collected this month" comes from the same database snapshot as the rows.
 */
data class InvoiceSummary(
    val id: Long,
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
    val paidCentavos: Long = 0,
    val collectedInMonthCentavos: Long = 0,
    val isVoid: Boolean = false,
) {
    /** What is still owed. Never negative: payments can't exceed the invoice amount. A void invoice owes nothing. */
    val balanceCentavos: Long get() = if (isVoid) 0 else amountCentavos - paidCentavos
    val isPaid: Boolean get() = paidCentavos >= amountCentavos
}

/** Validated values for creating or editing an invoice. Never carries payment state. */
data class InvoiceInput(
    val invoiceNumber: String,
    val clientName: String,
    val amountCentavos: Long,
    val dueDate: LocalDate,
)
