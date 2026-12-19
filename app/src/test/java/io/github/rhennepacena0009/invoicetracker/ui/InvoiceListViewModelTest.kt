package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.testing.FakeInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListEvent
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListUiState
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    @Test
    fun `no invoices shows the empty state`() = runTest {
        val viewModel = InvoiceListViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        assertEquals(InvoiceListUiState.Empty, viewModel.uiState.value)
    }

    @Test
    fun `stored invoices are listed by due date and the list follows new writes`() = runTest {
        repository.seed(invoice(id = 1, due = LocalDate.of(2027, 2, 1)), invoice(id = 2, due = LocalDate.of(2027, 1, 1)))
        val viewModel = InvoiceListViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        assertEquals(listOf(2L, 1L), (viewModel.uiState.value as InvoiceListUiState.Content).invoices.map { it.id })

        repository.markPaid(1)

        val rows = (viewModel.uiState.value as InvoiceListUiState.Content).invoices
        assertEquals(true, rows.single { it.id == 1L }.isPaid)
    }

    @Test
    fun `a read failure shows an error and retry recovers`() = runTest {
        repository.seed(invoice(id = 1))
        repository.failObserve = true
        val viewModel = InvoiceListViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        assertEquals(InvoiceListUiState.Error, viewModel.uiState.value)

        repository.failObserve = false
        viewModel.onEvent(InvoiceListEvent.RetryClicked)

        assertEquals(1, (viewModel.uiState.value as InvoiceListUiState.Content).invoices.size)
    }

    private fun invoice(id: Long, due: LocalDate = LocalDate.of(2027, 1, 15)) =
        Invoice(id, "INV-00$id", "Client $id", 100_000, due, paidAt = null)
}
