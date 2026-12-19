package io.github.rhennepacena0009.invoicetracker.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataLoader
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataResult
import io.github.rhennepacena0009.invoicetracker.ui.common.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface InvoiceListUiState {
    data object Loading : InvoiceListUiState
    data object Empty : InvoiceListUiState
    data class Content(val invoices: List<InvoiceSummary>) : InvoiceListUiState
    data object Error : InvoiceListUiState
}

/** The debug-only sample data action. Release builds are always [Unavailable]. */
sealed interface SampleDataStatus {
    data object Unavailable : SampleDataStatus
    data object Idle : SampleDataStatus
    data object Adding : SampleDataStatus
    data class Finished(val result: SampleDataResult) : SampleDataStatus
    data object Failed : SampleDataStatus
}

sealed interface InvoiceListEvent {
    data object RetryClicked : InvoiceListEvent
    data object AddSampleDataClicked : InvoiceListEvent
    data object SampleDataMessageShown : InvoiceListEvent
}

/** Reads straight from Room: rows refresh automatically after any successful write. */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceListViewModel(
    repository: InvoiceRepository,
    private val sampleDataLoader: SampleDataLoader? = null,
) : ViewModel() {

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

    private val _sampleData = MutableStateFlow(
        if (sampleDataLoader == null) SampleDataStatus.Unavailable else SampleDataStatus.Idle,
    )
    val sampleData: StateFlow<SampleDataStatus> = _sampleData.asStateFlow()

    fun onEvent(event: InvoiceListEvent) {
        when (event) {
            InvoiceListEvent.RetryClicked -> loadAttempt.update { it + 1 }
            InvoiceListEvent.AddSampleDataClicked -> addSampleData()
            InvoiceListEvent.SampleDataMessageShown -> _sampleData.update { status ->
                if (status is SampleDataStatus.Finished || status == SampleDataStatus.Failed) SampleDataStatus.Idle else status
            }
        }
    }

    private fun addSampleData() {
        val loader = sampleDataLoader ?: return
        if (_sampleData.value == SampleDataStatus.Adding) return
        _sampleData.value = SampleDataStatus.Adding
        viewModelScope.launch {
            _sampleData.value = try {
                SampleDataStatus.Finished(loader.addSampleInvoices())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SampleDataStatus.Failed
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { InvoiceListViewModel(appContainer.invoiceRepository, appContainer.sampleDataLoader) }
        }
    }
}
