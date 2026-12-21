package io.github.rhennepacena0009.invoicetracker.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.model.CollectionTotals
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.model.statusOn
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataLoader
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataResult
import io.github.rhennepacena0009.invoicetracker.ui.common.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** Which invoices the list shows. Unpaid includes overdue ones; Overdue is a subset of Unpaid. */
enum class InvoiceFilter { All, Unpaid, Overdue, Paid }

/** List orders. Every order ends with the invoice ID, so equal values always come out the same way. */
enum class InvoiceSort { DueDate, AmountDue, ClientName, RecentlyAdded }

/** What the user has chosen to see. Kept in the ViewModel only, like drafts: no invoice text in saved state. */
data class ListControls(
    val filter: InvoiceFilter = InvoiceFilter.All,
    val query: String = "",
    val sort: InvoiceSort = InvoiceSort.DueDate,
)

sealed interface InvoiceListUiState {
    data object Loading : InvoiceListUiState
    data object Empty : InvoiceListUiState

    /**
     * [invoices] is every stored invoice. [totals] always covers all of them; search and filter only
     * change [visibleInvoices] and the chip counts.
     */
    data class Content(
        val invoices: List<InvoiceSummary>,
        val today: LocalDate,
        val controls: ListControls = ListControls(),
    ) : InvoiceListUiState {
        val filter: InvoiceFilter get() = controls.filter
        val query: String get() = controls.query
        val sort: InvoiceSort get() = controls.sort

        val totals: CollectionTotals = CollectionTotals.of(invoices, today)

        private val matching: List<InvoiceSummary> = invoices.matching(controls.query)

        /** How many search matches each filter would show. */
        val filterCounts: Map<InvoiceFilter, Int> = InvoiceFilter.entries.associateWith { filter ->
            matching.count { it.passes(filter, today) }
        }

        val visibleInvoices: List<InvoiceSummary> =
            matching.filter { it.passes(controls.filter, today) }.sortedWith(controls.sort.comparator)
    }
    data object Error : InvoiceListUiState
}

private fun InvoiceSummary.passes(filter: InvoiceFilter, today: LocalDate): Boolean = when (filter) {
    // Void invoices appear only under All: they are neither owed nor paid.
    InvoiceFilter.All -> true
    InvoiceFilter.Unpaid -> !isVoid && !isPaid
    InvoiceFilter.Overdue -> statusOn(today) == PaymentStatus.Overdue
    InvoiceFilter.Paid -> !isVoid && isPaid
}

/** Case-insensitive match on invoice number or client name; a blank query matches everything. */
internal fun List<InvoiceSummary>.matching(query: String): List<InvoiceSummary> {
    val text = query.trim()
    if (text.isEmpty()) return this
    return filter { it.invoiceNumber.contains(text, ignoreCase = true) || it.clientName.contains(text, ignoreCase = true) }
}

private val byId = compareBy<InvoiceSummary> { it.id }

internal val InvoiceSort.comparator: Comparator<InvoiceSummary>
    get() = when (this) {
        InvoiceSort.DueDate -> compareBy<InvoiceSummary> { it.dueDate }.then(byId)
        InvoiceSort.AmountDue -> compareByDescending<InvoiceSummary> { it.balanceCentavos }.thenBy { it.dueDate }.then(byId)
        InvoiceSort.ClientName -> compareBy(String.CASE_INSENSITIVE_ORDER) { it: InvoiceSummary -> it.clientName }
            .thenBy { it.dueDate }.then(byId)
        InvoiceSort.RecentlyAdded -> compareByDescending { it.id }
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
    data class FilterSelected(val filter: InvoiceFilter) : InvoiceListEvent
    data class QueryChanged(val query: String) : InvoiceListEvent
    data class SortSelected(val sort: InvoiceSort) : InvoiceListEvent
    data object NewInvoiceClicked : InvoiceListEvent
    data object AddSampleDataClicked : InvoiceListEvent
    data object SampleDataMessageShown : InvoiceListEvent
}

/** Reads straight from Room: rows refresh automatically after any successful write. */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceListViewModel(
    repository: InvoiceRepository,
    today: Flow<LocalDate>,
    private val sampleDataLoader: SampleDataLoader? = null,
) : ViewModel() {

    private val loadAttempt = MutableStateFlow(0)
    private val controls = MutableStateFlow(ListControls())

    /**
     * Room re-emits after every successful write, so rows and totals refresh on their own. A new
     * calendar month asks Room again, for that month's collections.
     */
    val uiState: StateFlow<InvoiceListUiState> = loadAttempt
        .flatMapLatest {
            today.flatMapLatest { date ->
                repository.observeInvoices(YearMonth.from(date)).map { invoices -> invoices to date }
            }.combine(controls) { (invoices, date), controls ->
                if (invoices.isEmpty()) InvoiceListUiState.Empty else InvoiceListUiState.Content(invoices, date, controls)
            }.catch { emit(InvoiceListUiState.Error) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvoiceListUiState.Loading)

    private val _sampleData = MutableStateFlow(
        if (sampleDataLoader == null) SampleDataStatus.Unavailable else SampleDataStatus.Idle,
    )
    val sampleData: StateFlow<SampleDataStatus> = _sampleData.asStateFlow()

    fun onEvent(event: InvoiceListEvent) {
        when (event) {
            InvoiceListEvent.RetryClicked -> loadAttempt.update { it + 1 }
            is InvoiceListEvent.FilterSelected -> controls.update { it.copy(filter = event.filter) }
            is InvoiceListEvent.QueryChanged -> controls.update { it.copy(query = event.query) }
            is InvoiceListEvent.SortSelected -> controls.update { it.copy(sort = event.sort) }
            // The new invoice must be visible after saving: it starts unpaid (and usually not overdue),
            // and a search would most likely not match it.
            InvoiceListEvent.NewInvoiceClicked -> controls.update {
                it.copy(
                    filter = if (it.filter == InvoiceFilter.Unpaid) InvoiceFilter.Unpaid else InvoiceFilter.All,
                    query = "",
                )
            }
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
            initializer { InvoiceListViewModel(appContainer.invoiceRepository, appContainer.today, appContainer.sampleDataLoader) }
        }
    }
}
