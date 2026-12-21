package io.github.rhennepacena0009.invoicetracker.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.MarkPaidResult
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

data class InvoiceDetailUiState(
    val content: DetailContent = DetailContent.Loading,
    val showMarkPaidDialog: Boolean = false,
    val isMarkingPaid: Boolean = false,
    val markPaidFailed: Boolean = false,
) {
    /** Mark Paid is offered only for a loaded, unpaid invoice. */
    val canMarkPaid: Boolean
        get() = (content as? DetailContent.Loaded)?.invoice?.isPaid == false
}

sealed interface InvoiceDetailEvent {
    data object MarkPaidClicked : InvoiceDetailEvent
    data object MarkPaidConfirmed : InvoiceDetailEvent
    data object MarkPaidDismissed : InvoiceDetailEvent
    data object RetryLoadClicked : InvoiceDetailEvent
}

/** What the user is doing on this screen, kept apart from the invoice that Room reports. */
private data class MarkPaidActivity(
    val showDialog: Boolean = false,
    /** A Mark Paid write has started and the stored invoice has not shown as paid yet. */
    val inFlight: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Shows one invoice straight from Room. Mark Paid is never applied optimistically: the screen
 * shows Paid only once the database reports the payment time set by the conditional update.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceDetailViewModel(
    private val invoiceId: Long,
    private val repository: InvoiceRepository,
    today: Flow<LocalDate>,
) : ViewModel() {

    private val loadAttempt = MutableStateFlow(0)
    private val activity = MutableStateFlow(MarkPaidActivity())

    private val content = loadAttempt.flatMapLatest {
        combine<_, _, DetailContent>(repository.observeInvoice(invoiceId), today) { invoice, today ->
            if (invoice == null) DetailContent.NotFound else DetailContent.Loaded(invoice, invoice.statusOn(today))
        }.catch { emit(DetailContent.Failed) }
    }

    val uiState: StateFlow<InvoiceDetailUiState> = combine(content, activity) { content, activity ->
        val loaded = content as? DetailContent.Loaded
        val stillUnpaid = loaded != null && !loaded.invoice.isPaid
        InvoiceDetailUiState(
            content = content,
            showMarkPaidDialog = activity.showDialog && stillUnpaid,
            // Stays busy until Room shows the payment, so the button can't flash back in between.
            isMarkingPaid = activity.inFlight && stillUnpaid,
            markPaidFailed = activity.failed && stillUnpaid,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvoiceDetailUiState())

    fun onEvent(event: InvoiceDetailEvent) {
        when (event) {
            InvoiceDetailEvent.MarkPaidClicked -> {
                val state = uiState.value
                if (state.canMarkPaid && !state.isMarkingPaid) {
                    activity.update { it.copy(showDialog = true) }
                }
            }
            InvoiceDetailEvent.MarkPaidDismissed -> activity.update { it.copy(showDialog = false) }
            InvoiceDetailEvent.MarkPaidConfirmed -> markPaid()
            InvoiceDetailEvent.RetryLoadClicked -> loadAttempt.update { it + 1 }
        }
    }

    private fun markPaid() {
        if (activity.value.inFlight || !uiState.value.canMarkPaid) {
            activity.update { it.copy(showDialog = false) }
            return
        }
        activity.value = MarkPaidActivity(inFlight = true)
        viewModelScope.launch {
            val result = try {
                repository.markPaid(invoiceId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            when (result) {
                // The observed invoice turns paid by itself; inFlight then no longer shows.
                MarkPaidResult.Recorded, MarkPaidResult.AlreadyPaid -> Unit
                // The observed invoice turns into NotFound by itself.
                MarkPaidResult.NotFound -> activity.value = MarkPaidActivity()
                null -> activity.value = MarkPaidActivity(failed = true)
            }
        }
    }

    companion object {
        fun factory(invoiceId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { InvoiceDetailViewModel(invoiceId, appContainer.invoiceRepository, appContainer.today) }
        }
    }
}
