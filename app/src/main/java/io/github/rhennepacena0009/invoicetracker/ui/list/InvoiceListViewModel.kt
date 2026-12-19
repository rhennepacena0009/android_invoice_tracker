package io.github.rhennepacena0009.invoicetracker.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.ui.common.appContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

sealed interface InvoiceListUiState {
    data object Loading : InvoiceListUiState
    data object Empty : InvoiceListUiState
    data class Content(val invoices: List<InvoiceSummary>) : InvoiceListUiState
    data object Error : InvoiceListUiState
}

sealed interface InvoiceListEvent {
    data object RetryClicked : InvoiceListEvent
}

/** Reads straight from Room: rows refresh automatically after any successful write. */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceListViewModel(repository: InvoiceRepository) : ViewModel() {

    private val loadAttempt = MutableStateFlow(0)

    val uiState: StateFlow<InvoiceListUiState> = loadAttempt
        .flatMapLatest {
            repository.observeInvoices()
                .map { invoices ->
                    if (invoices.isEmpty()) InvoiceListUiState.Empty else InvoiceListUiState.Content(invoices)
                }
                .catch { emit(InvoiceListUiState.Error) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvoiceListUiState.Loading)

    fun onEvent(event: InvoiceListEvent) {
        when (event) {
            InvoiceListEvent.RetryClicked -> loadAttempt.update { it + 1 }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { InvoiceListViewModel(appContainer.invoiceRepository) }
        }
    }
}
