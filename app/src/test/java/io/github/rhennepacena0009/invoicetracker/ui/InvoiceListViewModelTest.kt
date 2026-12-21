package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataResult
import io.github.rhennepacena0009.invoicetracker.testing.FakeInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceFilter
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListEvent
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListUiState
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListViewModel
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceSort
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
import java.math.BigInteger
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
        assertEquals(1, content().totals.outstandingCount)
    }

    @Test
    fun `starting a new invoice leaves filters that would hide it, keeps Unpaid, and clears the search`() = runTest {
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

        viewModel.onEvent(InvoiceListEvent.FilterSelected(InvoiceFilter.Overdue))
        viewModel.onEvent(InvoiceListEvent.QueryChanged("client 1"))
        viewModel.onEvent(InvoiceListEvent.NewInvoiceClicked)
        assertEquals(InvoiceFilter.All, filter())
        assertEquals("", (viewModel.uiState.value as InvoiceListUiState.Content).query)
    }

    @Test
    fun `search matches number or client in any case, combines with the filter, and leaves totals alone`() = runTest {
        repository.seed(
            invoice(id = 1, client = "Sample Studio"),
            invoice(id = 2, client = "Example Bakery"),
            invoice(id = 3, client = "Studio Nine"),
        )
        repository.markPaid(3)
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun content() = viewModel.uiState.value as InvoiceListUiState.Content
        val allTotals = content().totals

        viewModel.onEvent(InvoiceListEvent.QueryChanged("  STUDIO "))
        assertEquals(listOf(1L, 3L), content().visibleInvoices.map { it.id })
        assertEquals(mapOf(InvoiceFilter.All to 2, InvoiceFilter.Unpaid to 1, InvoiceFilter.Overdue to 0, InvoiceFilter.Paid to 1), content().filterCounts)

        viewModel.onEvent(InvoiceListEvent.FilterSelected(InvoiceFilter.Paid))
        assertEquals(listOf(3L), content().visibleInvoices.map { it.id })

        viewModel.onEvent(InvoiceListEvent.QueryChanged("inv-002"))
        assertEquals(emptyList<Long>(), content().visibleInvoices.map { it.id })
        assertEquals(allTotals, content().totals)
    }

    @Test
    fun `every sort is deterministic, with the invoice id breaking ties`() = runTest {
        val due = LocalDate.of(2027, 1, 15)
        repository.seed(
            invoice(id = 1, client = "beta", due = due, amount = 500),
            invoice(id = 2, client = "Alpha", due = due, amount = 900),
            invoice(id = 3, client = "alpha", due = due.minusDays(1), amount = 500),
            invoice(id = 4, client = "Beta", due = due, amount = 500),
        )
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun order(sort: InvoiceSort): List<Long> {
            viewModel.onEvent(InvoiceListEvent.SortSelected(sort))
            return (viewModel.uiState.value as InvoiceListUiState.Content).visibleInvoices.map { it.id }
        }

        assertEquals(listOf(3L, 1L, 2L, 4L), order(InvoiceSort.DueDate))
        assertEquals(listOf(2L, 3L, 1L, 4L), order(InvoiceSort.AmountDue))
        assertEquals(listOf(3L, 2L, 1L, 4L), order(InvoiceSort.ClientName))
        assertEquals(listOf(4L, 3L, 2L, 1L), order(InvoiceSort.RecentlyAdded))
    }

    @Test
    fun `totals refresh after a write and count only this month's collections`() = runTest {
        val due = LocalDate.of(2026, 12, 1)
        today.value = LocalDate.of(2026, 12, 19) // the fake repository records payments on 2026-12-19
        repository.seed(invoice(id = 1, due = due, amount = 100_000), invoice(id = 2, due = due.plusMonths(1), amount = 40_000))
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun totals() = (viewModel.uiState.value as InvoiceListUiState.Content).totals
        assertEquals(BigInteger.valueOf(140_000), totals().outstandingCentavos)
        assertEquals(BigInteger.valueOf(100_000), totals().overdueCentavos)

        repository.markPaid(1)

        assertEquals(BigInteger.valueOf(40_000), totals().outstandingCentavos)
        assertEquals(BigInteger.ZERO, totals().overdueCentavos)
        assertEquals(BigInteger.valueOf(100_000), totals().collectedThisMonthCentavos)

        today.value = LocalDate.of(2027, 1, 2) // a new month starts with nothing collected yet
        assertEquals(BigInteger.ZERO, totals().collectedThisMonthCentavos)
    }

    @Test
    fun `the overdue count follows the date and ignores paid invoices`() = runTest {
        val due = LocalDate.of(2027, 1, 15)
        repository.seed(invoice(id = 1, due = due), invoice(id = 2, due = due), invoice(id = 3, due = due.plusDays(1)))
        repository.markPaid(2)
        today.value = due
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun overdue() = (viewModel.uiState.value as InvoiceListUiState.Content).totals.overdueCount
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

    private fun invoice(
        id: Long,
        due: LocalDate = LocalDate.of(2027, 1, 15),
        client: String = "Client $id",
        amount: Long = 100_000,
    ) = Invoice(id, "INV-00$id", client, amount, due)

    @Test
    fun `a void invoice is listed only under All`() = runTest {
        repository.seed(invoice(id = 1), invoice(id = 2))
        repository.voidInvoice(2, "Duplicate")
        val viewModel = InvoiceListViewModel(repository, today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        fun content() = viewModel.uiState.value as InvoiceListUiState.Content

        assertEquals(listOf(1L, 2L), content().visibleInvoices.map { it.id })
        assertEquals(
            mapOf(InvoiceFilter.All to 2, InvoiceFilter.Unpaid to 1, InvoiceFilter.Overdue to 0, InvoiceFilter.Paid to 0),
            content().filterCounts,
        )
        assertEquals(1, content().totals.outstandingCount)
    }
}
