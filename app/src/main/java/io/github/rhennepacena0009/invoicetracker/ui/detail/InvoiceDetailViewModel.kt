package io.github.rhennepacena0009.invoicetracker.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.model.AmountParseResult
import io.github.rhennepacena0009.invoicetracker.model.AmountParser
import io.github.rhennepacena0009.invoicetracker.model.Invoice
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

/**
 * An open payment dialog. [requestId] is created when the dialog opens and reused for every attempt
 * from it, so a double tap or a retry after an unclear failure can never record the payment twice.
 */
sealed interface PaymentDialog {
    val requestId: String

    /** Records exactly the remaining balance. */
    data class MarkPaid(override val requestId: String) : PaymentDialog

    /** Records part of the balance. [amount] is exactly what is in the field. */
    data class RecordPayment(
        override val requestId: String,
        val amount: String = "",
        val error: PaymentAmountError? = null,
    ) : PaymentDialog
}

data class InvoiceDetailUiState(
    val content: DetailContent = DetailContent.Loading,
    val dialog: PaymentDialog? = null,
    /** A payment write is running, or has finished and Room doesn't show it yet. */
    val isRecording: Boolean = false,
    val paymentFailed: Boolean = false,
) {
    /** Payments are offered only for a loaded invoice that still has something owed. */
    val canRecordPayment: Boolean
        get() = (content as? DetailContent.Loaded)?.invoice?.isPaid == false
}

sealed interface InvoiceDetailEvent {
    data object MarkPaidClicked : InvoiceDetailEvent
    data object RecordPaymentClicked : InvoiceDetailEvent
    data class PaymentAmountChanged(val amount: String) : InvoiceDetailEvent
    data object PaymentConfirmed : InvoiceDetailEvent
    data object PaymentDismissed : InvoiceDetailEvent
    data object RetryLoadClicked : InvoiceDetailEvent
}

/** What the user is doing on this screen, kept apart from the invoice that Room reports. */
private data class PaymentActivity(
    val dialog: PaymentDialog? = null,
    val inFlight: Boolean = false,
    /** After a successful write: the paid total Room should report. Busy until it does. */
    val awaitingPaidCentavos: Long? = null,
    val failed: Boolean = false,
)

/**
 * Shows one invoice and its payments straight from Room. Payments are never applied optimistically:
 * balance and status change only once the database reports the new payment.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceDetailViewModel(
    private val invoiceId: Long,
    private val repository: InvoiceRepository,
    today: Flow<LocalDate>,
    private val newRequestId: () -> String = InvoiceRepository::newRequestId,
) : ViewModel() {

    private val loadAttempt = MutableStateFlow(0)
    private val activity = MutableStateFlow(PaymentActivity())

    private val content = loadAttempt.flatMapLatest {
        combine<_, _, DetailContent>(repository.observeInvoice(invoiceId), today) { invoice, today ->
            if (invoice == null) DetailContent.NotFound else DetailContent.Loaded(invoice, invoice.statusOn(today))
        }.catch { emit(DetailContent.Failed) }
    }

    val uiState: StateFlow<InvoiceDetailUiState> = combine(content, activity) { content, activity ->
        val invoice = (content as? DetailContent.Loaded)?.invoice
        val stillOwed = invoice != null && !invoice.isPaid
        val awaiting = activity.awaitingPaidCentavos
        InvoiceDetailUiState(
            content = content,
            dialog = activity.dialog.takeIf { stillOwed },
            isRecording = stillOwed && (activity.inFlight || (awaiting != null && invoice.paidCentavos < awaiting)),
            paymentFailed = activity.failed && stillOwed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvoiceDetailUiState())

    fun onEvent(event: InvoiceDetailEvent) {
        when (event) {
            InvoiceDetailEvent.MarkPaidClicked -> openDialog { PaymentDialog.MarkPaid(newRequestId()) }
            InvoiceDetailEvent.RecordPaymentClicked -> openDialog { PaymentDialog.RecordPayment(newRequestId()) }
            is InvoiceDetailEvent.PaymentAmountChanged -> activity.update { current ->
                val dialog = current.dialog as? PaymentDialog.RecordPayment
                if (dialog == null || current.inFlight) current
                else current.copy(dialog = dialog.copy(amount = event.amount, error = null), failed = false)
            }
            InvoiceDetailEvent.PaymentConfirmed -> confirm()
            InvoiceDetailEvent.PaymentDismissed -> activity.update { if (it.inFlight) it else it.copy(dialog = null, failed = false) }
            InvoiceDetailEvent.RetryLoadClicked -> loadAttempt.update { it + 1 }
        }
    }

    private fun openDialog(create: () -> PaymentDialog) {
        val state = uiState.value
        if (state.canRecordPayment && !state.isRecording && state.dialog == null) {
            activity.update { it.copy(dialog = create(), failed = false) }
        }
    }

    private fun confirm() {
        val state = uiState.value
        val invoice = (state.content as? DetailContent.Loaded)?.invoice ?: return
        val dialog = state.dialog ?: return
        if (state.isRecording || invoice.isPaid) return

        val amount: Long? = when (dialog) {
            is PaymentDialog.MarkPaid -> null
            is PaymentDialog.RecordPayment -> when (val parsed = AmountParser.parse(dialog.amount)) {
                is AmountParseResult.Valid ->
                    if (parsed.centavos > invoice.balanceCentavos) return showError(PaymentAmountError.ExceedsBalance)
                    else parsed.centavos
                AmountParseResult.Blank -> return showError(PaymentAmountError.Required)
                AmountParseResult.InvalidFormat -> return showError(PaymentAmountError.InvalidFormat)
                AmountParseResult.TooLarge -> return showError(PaymentAmountError.ExceedsBalance)
                AmountParseResult.TooManyDecimals -> return showError(PaymentAmountError.TooManyDecimals)
                AmountParseResult.NotPositive -> return showError(PaymentAmountError.NotPositive)
            }
        }

        activity.update { it.copy(inFlight = true, failed = false) }
        viewModelScope.launch {
            val result = try {
                if (amount == null) repository.markPaid(invoiceId, dialog.requestId)
                else repository.recordPayment(invoiceId, amount, dialog.requestId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The dialog stays open with the same request ID, so trying again can't double-record.
                activity.update { it.copy(inFlight = false, failed = true) }
                return@launch
            }
            activity.update { current ->
                when (result) {
                    is PaymentResult.Recorded -> PaymentActivity(
                        // A repeat of an earlier attempt is already in the observed total.
                        awaitingPaidCentavos = if (result.repeated) null else invoice.paidCentavos + result.amountCentavos,
                    )
                    // Paid meanwhile, e.g. from another pane: the observed invoice turns paid by itself.
                    PaymentResult.AlreadyPaid -> PaymentActivity()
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
                    PaymentResult.NotFound -> PaymentActivity()
                }
            }
        }
    }

    private fun showError(error: PaymentAmountError) {
        activity.update { current ->
            val dialog = current.dialog as? PaymentDialog.RecordPayment ?: return@update current
            current.copy(dialog = dialog.copy(error = error))
        }
    }

    companion object {
        fun factory(invoiceId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { InvoiceDetailViewModel(invoiceId, appContainer.invoiceRepository, appContainer.today) }
        }
    }
}
