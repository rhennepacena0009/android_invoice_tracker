package io.github.rhennepacena0009.invoicetracker.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.ReversalResult
import io.github.rhennepacena0009.invoicetracker.data.repository.VoidResult
import io.github.rhennepacena0009.invoicetracker.model.AmountParseResult
import io.github.rhennepacena0009.invoicetracker.model.AmountParser
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.MaxReasonLength
import io.github.rhennepacena0009.invoicetracker.model.PaymentDetails
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.model.statusOn
import io.github.rhennepacena0009.invoicetracker.ui.common.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface DetailContent {
    data object Loading : DetailContent
    data object NotFound : DetailContent
    data object Failed : DetailContent
    data class Loaded(val invoice: Invoice, val status: PaymentStatus) : DetailContent
}

enum class PaymentAmountError { Required, InvalidFormat, TooManyDecimals, NotPositive, ExceedsBalance }

/** Optional facts typed into a payment dialog, exactly as entered. */
data class PaymentDetailsInput(
    val method: PaymentMethod? = null,
    val reference: String = "",
    val note: String = "",
) {
    fun toDetails(): PaymentDetails = PaymentDetails(method, reference, note)
}

/**
 * An open payment dialog. [requestId] is created when the dialog opens and reused for every attempt
 * from it, so a double tap or a retry after an unclear failure can never record the payment twice.
 */
sealed interface PaymentDialog {
    val requestId: String
    val details: PaymentDetailsInput

    /** Records exactly the remaining balance. */
    data class MarkPaid(
        override val requestId: String,
        override val details: PaymentDetailsInput = PaymentDetailsInput(),
    ) : PaymentDialog

    /** Records part of the balance. [amount] is exactly what is in the field. */
    data class RecordPayment(
        override val requestId: String,
        val amount: String = "",
        val error: PaymentAmountError? = null,
        override val details: PaymentDetailsInput = PaymentDetailsInput(),
    ) : PaymentDialog
}

/** Asking for the reason to reverse one payment. [requestId] works as for [PaymentDialog]. */
data class ReversalDialog(
    val paymentId: Long,
    val requestId: String,
    val reason: String = "",
    val reasonMissing: Boolean = false,
    val failed: Boolean = false,
)

/** Asking for the reason to void the invoice. */
data class VoidDialog(
    val reason: String = "",
    val reasonMissing: Boolean = false,
    val failed: Boolean = false,
)

data class InvoiceDetailUiState(
    val content: DetailContent = DetailContent.Loading,
    val dialog: PaymentDialog? = null,
    /** A payment write is running, or has finished and Room doesn't show it yet. */
    val isRecording: Boolean = false,
    val paymentFailed: Boolean = false,
    val reversal: ReversalDialog? = null,
    val voidDialog: VoidDialog? = null,
    /** A reversal or void is being written. */
    val isUpdating: Boolean = false,
) {
    private val invoice: Invoice? get() = (content as? DetailContent.Loaded)?.invoice

    /** Payments are offered only for a loaded invoice that still has something owed and isn't void. */
    val canRecordPayment: Boolean get() = invoice?.canRecordPayment == true

    /** Reversals are offered on a loaded invoice that isn't void. */
    val canReverse: Boolean get() = invoice?.isVoid == false

    /** Void is offered (and explained when not possible yet) for any loaded invoice that isn't void. */
    val canOfferVoid: Boolean get() = invoice?.isVoid == false
}

sealed interface InvoiceDetailEvent {
    data object MarkPaidClicked : InvoiceDetailEvent
    data object RecordPaymentClicked : InvoiceDetailEvent
    data class PaymentAmountChanged(val amount: String) : InvoiceDetailEvent
    data class PaymentMethodSelected(val method: PaymentMethod?) : InvoiceDetailEvent
    data class PaymentReferenceChanged(val reference: String) : InvoiceDetailEvent
    data class PaymentNoteChanged(val note: String) : InvoiceDetailEvent
    data object PaymentConfirmed : InvoiceDetailEvent
    data object PaymentDismissed : InvoiceDetailEvent

    data class ReversePaymentClicked(val paymentId: Long) : InvoiceDetailEvent
    data class ReversalReasonChanged(val reason: String) : InvoiceDetailEvent
    data object ReversalConfirmed : InvoiceDetailEvent
    data object ReversalDismissed : InvoiceDetailEvent

    data object VoidClicked : InvoiceDetailEvent
    data class VoidReasonChanged(val reason: String) : InvoiceDetailEvent
    data object VoidConfirmed : InvoiceDetailEvent
    data object VoidDismissed : InvoiceDetailEvent

    data object RetryLoadClicked : InvoiceDetailEvent
}

/** What the user is doing on this screen, kept apart from the invoice that Room reports. */
private data class Activity(
    val dialog: PaymentDialog? = null,
    val reversal: ReversalDialog? = null,
    val voidDialog: VoidDialog? = null,
    val inFlight: Boolean = false,
    /** After a successful payment: the paid total Room should report. Busy until it does. */
    val awaitingPaidCentavos: Long? = null,
    val failed: Boolean = false,
) {
    val hasDialog: Boolean get() = dialog != null || reversal != null || voidDialog != null
}

/**
 * Shows one invoice and its payments straight from Room. Writes are never applied optimistically:
 * balance, history and status change only once the database reports them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceDetailViewModel(
    private val invoiceId: Long,
    private val repository: InvoiceRepository,
    today: Flow<LocalDate>,
    private val newRequestId: () -> String = InvoiceRepository::newRequestId,
) : ViewModel() {

    private val loadAttempt = MutableStateFlow(0)
    private val activity = MutableStateFlow(Activity())

    private val content = loadAttempt.flatMapLatest {
        combine<_, _, DetailContent>(repository.observeInvoice(invoiceId), today) { invoice, today ->
            if (invoice == null) DetailContent.NotFound else DetailContent.Loaded(invoice, invoice.statusOn(today))
        }.catch { emit(DetailContent.Failed) }
    }

    val uiState: StateFlow<InvoiceDetailUiState> = combine(content, activity) { content, activity ->
        val invoice = (content as? DetailContent.Loaded)?.invoice
        val canPay = invoice?.canRecordPayment == true
        val awaiting = activity.awaitingPaidCentavos
        val paymentInFlight = activity.inFlight && activity.dialog != null
        // A dialog whose subject is gone (paid elsewhere, already reversed, voided) closes by itself.
        val reversal = activity.reversal?.takeIf { dialog ->
            invoice?.isVoid == false && invoice.payments.any { it.id == dialog.paymentId && it.isActive }
        }
        InvoiceDetailUiState(
            content = content,
            dialog = activity.dialog.takeIf { canPay },
            isRecording = canPay && (paymentInFlight || (awaiting != null && invoice.paidCentavos < awaiting)),
            paymentFailed = activity.failed && canPay,
            reversal = reversal,
            voidDialog = activity.voidDialog.takeIf { invoice?.isVoid == false },
            isUpdating = activity.inFlight && (reversal != null || activity.voidDialog != null),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvoiceDetailUiState())

    fun onEvent(event: InvoiceDetailEvent) {
        when (event) {
            InvoiceDetailEvent.MarkPaidClicked -> openPaymentDialog { PaymentDialog.MarkPaid(newRequestId()) }
            InvoiceDetailEvent.RecordPaymentClicked -> openPaymentDialog { PaymentDialog.RecordPayment(newRequestId()) }
            is InvoiceDetailEvent.PaymentAmountChanged -> editPayment { dialog ->
                (dialog as? PaymentDialog.RecordPayment)?.copy(amount = event.amount, error = null) ?: dialog
            }
            is InvoiceDetailEvent.PaymentMethodSelected -> editDetails { it.copy(method = event.method) }
            is InvoiceDetailEvent.PaymentReferenceChanged ->
                editDetails { it.copy(reference = event.reference.take(PaymentDetails.MaxReferenceLength)) }
            is InvoiceDetailEvent.PaymentNoteChanged ->
                editDetails { it.copy(note = event.note.take(PaymentDetails.MaxNoteLength)) }
            InvoiceDetailEvent.PaymentConfirmed -> confirmPayment()
            InvoiceDetailEvent.PaymentDismissed -> dismiss { it.copy(dialog = null, failed = false) }

            is InvoiceDetailEvent.ReversePaymentClicked -> openReversal(event.paymentId)
            is InvoiceDetailEvent.ReversalReasonChanged -> activity.update { current ->
                val dialog = current.reversal
                if (dialog == null || current.inFlight) current
                else current.copy(reversal = dialog.copy(reason = event.reason.take(MaxReasonLength), reasonMissing = false, failed = false))
            }
            InvoiceDetailEvent.ReversalConfirmed -> confirmReversal()
            InvoiceDetailEvent.ReversalDismissed -> dismiss { it.copy(reversal = null) }

            InvoiceDetailEvent.VoidClicked -> {
                val state = uiState.value
                if (state.canOfferVoid && !state.isRecording && !activity.value.hasDialog) {
                    activity.update { it.copy(voidDialog = VoidDialog()) }
                }
            }
            is InvoiceDetailEvent.VoidReasonChanged -> activity.update { current ->
                val dialog = current.voidDialog
                if (dialog == null || current.inFlight) current
                else current.copy(voidDialog = dialog.copy(reason = event.reason.take(MaxReasonLength), reasonMissing = false, failed = false))
            }
            InvoiceDetailEvent.VoidConfirmed -> confirmVoid()
            InvoiceDetailEvent.VoidDismissed -> dismiss { it.copy(voidDialog = null) }

            InvoiceDetailEvent.RetryLoadClicked -> loadAttempt.update { it + 1 }
        }
    }

    /** Nothing closes while a write from it is running. */
    private fun dismiss(close: (Activity) -> Activity) {
        activity.update { if (it.inFlight) it else close(it) }
    }

    private fun openPaymentDialog(create: () -> PaymentDialog) {
        val state = uiState.value
        if (state.canRecordPayment && !state.isRecording && !activity.value.hasDialog) {
            activity.update { it.copy(dialog = create(), failed = false) }
        }
    }

    private fun editPayment(change: (PaymentDialog) -> PaymentDialog) {
        activity.update { current ->
            val dialog = current.dialog
            if (dialog == null || current.inFlight) current else current.copy(dialog = change(dialog), failed = false)
        }
    }

    private fun editDetails(change: (PaymentDetailsInput) -> PaymentDetailsInput) = editPayment { dialog ->
        when (dialog) {
            is PaymentDialog.MarkPaid -> dialog.copy(details = change(dialog.details))
            is PaymentDialog.RecordPayment -> dialog.copy(details = change(dialog.details))
        }
    }

    private fun confirmPayment() {
        val state = uiState.value
        val invoice = (state.content as? DetailContent.Loaded)?.invoice ?: return
        val dialog = state.dialog ?: return
        if (state.isRecording || !invoice.canRecordPayment) return

        val amount: Long? = when (dialog) {
            is PaymentDialog.MarkPaid -> null
            is PaymentDialog.RecordPayment -> when (val parsed = AmountParser.parse(dialog.amount)) {
                is AmountParseResult.Valid ->
                    if (parsed.centavos > invoice.balanceCentavos) return showAmountError(PaymentAmountError.ExceedsBalance)
                    else parsed.centavos
                AmountParseResult.Blank -> return showAmountError(PaymentAmountError.Required)
                AmountParseResult.InvalidFormat -> return showAmountError(PaymentAmountError.InvalidFormat)
                AmountParseResult.TooLarge -> return showAmountError(PaymentAmountError.ExceedsBalance)
                AmountParseResult.TooManyDecimals -> return showAmountError(PaymentAmountError.TooManyDecimals)
                AmountParseResult.NotPositive -> return showAmountError(PaymentAmountError.NotPositive)
            }
        }
        val details = dialog.details.toDetails()

        activity.update { it.copy(inFlight = true, failed = false) }
        viewModelScope.launch {
            val result = try {
                if (amount == null) repository.markPaid(invoiceId, details, dialog.requestId)
                else repository.recordPayment(invoiceId, amount, details, dialog.requestId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The dialog stays open with the same request ID, so trying again can't double-record.
                activity.update { it.copy(inFlight = false, failed = true) }
                return@launch
            }
            activity.update { current ->
                when (result) {
                    is PaymentResult.Recorded -> Activity(
                        // A repeat of an earlier attempt is already in the observed total.
                        awaitingPaidCentavos = if (result.repeated) null else invoice.paidCentavos + result.amountCentavos,
                    )
                    // Paid or voided meanwhile, e.g. from another pane: the observed invoice shows it by itself.
                    PaymentResult.AlreadyPaid, PaymentResult.InvoiceVoid -> Activity()
                    // The balance changed since the dialog opened: ask again against the new balance.
                    is PaymentResult.ExceedsBalance -> current.copy(
                        inFlight = false,
                        dialog = (current.dialog as? PaymentDialog.RecordPayment)?.copy(error = PaymentAmountError.ExceedsBalance),
                    )
                    PaymentResult.InvalidAmount -> current.copy(
                        inFlight = false,
                        dialog = (current.dialog as? PaymentDialog.RecordPayment)?.copy(error = PaymentAmountError.NotPositive),
                    )
                    // The observed invoice turns into NotFound by itself.
                    PaymentResult.NotFound -> Activity()
                }
            }
        }
    }

    private fun showAmountError(error: PaymentAmountError) {
        activity.update { current ->
            val dialog = current.dialog as? PaymentDialog.RecordPayment ?: return@update current
            current.copy(dialog = dialog.copy(error = error))
        }
    }

    private fun openReversal(paymentId: Long) {
        val state = uiState.value
        val invoice = (state.content as? DetailContent.Loaded)?.invoice ?: return
        if (!state.canReverse || state.isRecording || activity.value.hasDialog) return
        if (invoice.payments.none { it.id == paymentId && it.isActive }) return
        activity.update { it.copy(reversal = ReversalDialog(paymentId, newRequestId())) }
    }

    private fun confirmReversal() {
        val state = uiState.value
        val dialog = state.reversal ?: return
        if (state.isUpdating) return
        if (dialog.reason.isBlank()) {
            activity.update { it.copy(reversal = it.reversal?.copy(reasonMissing = true)) }
            return
        }
        activity.update { it.copy(inFlight = true, reversal = it.reversal?.copy(failed = false)) }
        viewModelScope.launch {
            val result = try {
                repository.reversePayment(dialog.paymentId, dialog.reason, dialog.requestId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                activity.update { it.copy(inFlight = false, reversal = it.reversal?.copy(failed = true)) }
                return@launch
            }
            activity.update { current ->
                when (result) {
                    ReversalResult.ReasonRequired -> current.copy(inFlight = false, reversal = current.reversal?.copy(reasonMissing = true))
                    // Done, done earlier, or gone: either way there is nothing left to ask.
                    ReversalResult.Reversed, ReversalResult.AlreadyReversed, ReversalResult.NotFound -> Activity()
                }
            }
        }
    }

    private fun confirmVoid() {
        val state = uiState.value
        val invoice = (state.content as? DetailContent.Loaded)?.invoice ?: return
        val dialog = state.voidDialog ?: return
        if (state.isUpdating || !invoice.canVoid) return
        if (dialog.reason.isBlank()) {
            activity.update { it.copy(voidDialog = it.voidDialog?.copy(reasonMissing = true)) }
            return
        }
        activity.update { it.copy(inFlight = true, voidDialog = it.voidDialog?.copy(failed = false)) }
        viewModelScope.launch {
            val result = try {
                repository.voidInvoice(invoiceId, dialog.reason)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                activity.update { it.copy(inFlight = false, voidDialog = it.voidDialog?.copy(failed = true)) }
                return@launch
            }
            activity.update { current ->
                when (result) {
                    VoidResult.ReasonRequired -> current.copy(inFlight = false, voidDialog = current.voidDialog?.copy(reasonMissing = true))
                    // A payment arrived meanwhile: the dialog stays and explains, from the observed invoice.
                    VoidResult.HasPayments -> current.copy(inFlight = false)
                    VoidResult.Voided, VoidResult.AlreadyVoid, VoidResult.NotFound -> Activity()
                }
            }
        }
    }

    companion object {
        fun factory(invoiceId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { InvoiceDetailViewModel(invoiceId, appContainer.invoiceRepository, appContainer.today) }
        }
    }
}
