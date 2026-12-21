package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataResult
import io.github.rhennepacena0009.invoicetracker.testing.FakeInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceFilter
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListEvent
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListUiState
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListViewModel
import io.github.rhennepacena0009.invoicetracker.ui.list.SampleDataStatus
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceListViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeInvoiceRepository()
    private val today = MutableStateFlow(LocalDate.of(2027, 1, 1))

    @Test
    fun `no invoices shows the empty state`() = runTest {
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        assertEquals(InvoiceListUiState.Empty, viewModel.uiState.value)
    }

    @Test
    fun `stored invoices are listed by due date and the list follows new writes`() = runTest {
        repository.seed(invoice(id = 1, due = LocalDate.of(2027, 2, 1)), invoice(id = 2, due = LocalDate.of(2027, 1, 1)))
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        assertEquals(listOf(2L, 1L), (viewModel.uiState.value as InvoiceListUiState.Content).invoices.map { it.id })

        repository.markPaid(1)

        val rows = (viewModel.uiState.value as InvoiceListUiState.Content).invoices
        assertEquals(true, rows.single { it.id == 1L }.isPaid)
    }

    @Test
    fun `filters narrow the list but the summary still covers every invoice`() = runTest {
        repository.seed(invoice(id = 1), invoice(id = 2), invoice(id = 3))
        repository.markPaid(2)
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun content() = viewModel.uiState.value as InvoiceListUiState.Content
        assertEquals(listOf(1L, 2L, 3L), content().visibleInvoices.map { it.id })

        viewModel.onEvent(InvoiceListEvent.FilterSelected(InvoiceFilter.Unpaid))
        assertEquals(listOf(1L, 3L), content().visibleInvoices.map { it.id })

        // Marking one paid moves it out of the Unpaid view at once.
        repository.markPaid(1)
        assertEquals(listOf(3L), content().visibleInvoices.map { it.id })

        viewModel.onEvent(InvoiceListEvent.FilterSelected(InvoiceFilter.Paid))
        assertEquals(listOf(1L, 2L), content().visibleInvoices.map { it.id })
        assertEquals(3, content().invoices.size)
        assertEquals(1, content().unpaidCount)
    }

    @Test
    fun `starting a new invoice leaves the Paid filter, which would hide it, but keeps Unpaid`() = runTest {
        repository.seed(invoice(id = 1))
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun filter() = (viewModel.uiState.value as InvoiceListUiState.Content).filter

        viewModel.onEvent(InvoiceListEvent.FilterSelected(InvoiceFilter.Unpaid))
        viewModel.onEvent(InvoiceListEvent.NewInvoiceClicked)
        assertEquals(InvoiceFilter.Unpaid, filter())

        viewModel.onEvent(InvoiceListEvent.FilterSelected(InvoiceFilter.Paid))
        viewModel.onEvent(InvoiceListEvent.NewInvoiceClicked)
        assertEquals(InvoiceFilter.All, filter())
    }

    @Test
    fun `the overdue count follows the date and ignores paid invoices`() = runTest {
        val due = LocalDate.of(2027, 1, 15)
        repository.seed(invoice(id = 1, due = due), invoice(id = 2, due = due), invoice(id = 3, due = due.plusDays(1)))
        repository.markPaid(2)
        today.value = due
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun overdue() = (viewModel.uiState.value as InvoiceListUiState.Content).overdueCount
        assertEquals(0, overdue())

        today.value = due.plusDays(1)

        assertEquals(1, overdue())
    }

    @Test
    fun `a read failure shows an error and retry recovers`() = runTest {
        repository.seed(invoice(id = 1))
        repository.failObserve = true
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        assertEquals(InvoiceListUiState.Error, viewModel.uiState.value)

        repository.failObserve = false
        viewModel.onEvent(InvoiceListEvent.RetryClicked)

        assertEquals(1, (viewModel.uiState.value as InvoiceListUiState.Content).invoices.size)
    }

    @Test
    fun `without a loader, as in release builds, sample data is not offered`() = runTest {
        val viewModel = InvoiceListViewModel(repository, today)

        viewModel.onEvent(InvoiceListEvent.AddSampleDataClicked)

        assertEquals(SampleDataStatus.Unavailable, viewModel.sampleData.value)
    }

    @Test
    fun `adding sample data shows progress, ignores repeat taps, then reports once`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val viewModel = InvoiceListViewModel(repository, today) {
            calls++
            gate.await()
            SampleDataResult.Added(1_000)
        }
        assertEquals(SampleDataStatus.Idle, viewModel.sampleData.value)

        viewModel.onEvent(InvoiceListEvent.AddSampleDataClicked)
        viewModel.onEvent(InvoiceListEvent.AddSampleDataClicked)
        assertEquals(SampleDataStatus.Adding, viewModel.sampleData.value)

        gate.complete(Unit)
        assertEquals(SampleDataStatus.Finished(SampleDataResult.Added(1_000)), viewModel.sampleData.value)
        assertEquals(1, calls)

        viewModel.onEvent(InvoiceListEvent.SampleDataMessageShown)
        assertEquals(SampleDataStatus.Idle, viewModel.sampleData.value)
    }

    @Test
    fun `a sample data failure is reported`() = runTest {
        val viewModel = InvoiceListViewModel(repository, today) { throw IOException("simulated") }

        viewModel.onEvent(InvoiceListEvent.AddSampleDataClicked)

        assertEquals(SampleDataStatus.Failed, viewModel.sampleData.value)
    }

    private fun invoice(id: Long, due: LocalDate = LocalDate.of(2027, 1, 15)) =
        Invoice(id, "INV-00$id", "Client $id", 100_000, due, paidAt = null)
}
