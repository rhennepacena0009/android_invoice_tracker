package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.testing.FakeInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.detail.DetailContent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailEvent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailUiState
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val paymentTime = Instant.parse("2026-12-19T03:00:00Z")
    private val repository = FakeInvoiceRepository(now = paymentTime)
    private val today = MutableStateFlow(LocalDate.of(2027, 1, 1))
    private val unpaid = Invoice(7, "INV-007", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15), paidAt = null)

    @Test
    fun `shows the stored invoice`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        assertEquals(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid), viewModel.uiState.value.content)
        assertTrue(viewModel.uiState.value.canMarkPaid)
    }

    @Test
    fun `a missing invoice shows not found`() = runTest {
        val viewModel = subscribedViewModel()

        assertEquals(DetailContent.NotFound, viewModel.uiState.value.content)
        assertFalse(viewModel.uiState.value.canMarkPaid)
    }

    @Test
    fun `mark paid asks first and records once confirmed`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        assertTrue(viewModel.uiState.value.showMarkPaidDialog)
        assertEquals(0, repository.writeCount)

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidConfirmed)

        val state = viewModel.uiState.value
        assertEquals(paymentTime, (state.content as DetailContent.Loaded).invoice.paidAt)
        assertFalse(state.showMarkPaidDialog)
        assertFalse(state.isMarkingPaid)
        assertFalse(state.canMarkPaid)
        assertEquals(1, repository.writeCount)
    }

    @Test
    fun `cancelling the dialog writes nothing`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidDismissed)

        assertFalse(viewModel.uiState.value.showMarkPaidDialog)
        assertNull(repository.stored(7)!!.paidAt)
        assertEquals(0, repository.writeCount)
    }

    @Test
    fun `while marking, the status stays unpaid and repeat taps do nothing`() = runTest {
        repository.seed(unpaid)
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidConfirmed)

        // No optimistic update: still unpaid until storage answers.
        assertMarking(viewModel.uiState.value)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidConfirmed)
        assertFalse(viewModel.uiState.value.showMarkPaidDialog)

        gate.complete(Unit)

        assertNotNull((viewModel.uiState.value.content as DetailContent.Loaded).invoice.paidAt)
        assertEquals(1, repository.writeCount)
    }

    @Test
    fun `a failed write keeps the invoice unpaid and can be retried`() = runTest {
        repository.seed(unpaid)
        repository.failWrites = true
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidConfirmed)

        var state = viewModel.uiState.value
        assertTrue(state.markPaidFailed)
        assertFalse(state.isMarkingPaid)
        assertTrue(state.canMarkPaid)
        assertNull(repository.stored(7)!!.paidAt)

        repository.failWrites = false
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidConfirmed)

        state = viewModel.uiState.value
        assertFalse(state.markPaidFailed)
        assertEquals(paymentTime, (state.content as DetailContent.Loaded).invoice.paidAt)
    }

    @Test
    fun `a paid invoice never offers mark paid again`() = runTest {
        val firstPayment = Instant.parse("2026-12-01T00:00:00Z")
        repository.seed(unpaid.copy(paidAt = firstPayment))
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidConfirmed)

        assertFalse(viewModel.uiState.value.showMarkPaidDialog)
        assertEquals(firstPayment, repository.stored(7)!!.paidAt)
        assertEquals(0, repository.writeCount)
    }

    @Test
    fun `edits made elsewhere show up without reloading`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        repository.seed(unpaid.copy(clientName = "Renamed Client"))

        assertEquals("Renamed Client", (viewModel.uiState.value.content as DetailContent.Loaded).invoice.clientName)
    }

    @Test
    fun `an open invoice turns overdue the day after its due date`() = runTest {
        repository.seed(unpaid) // due Jan 15
        today.value = LocalDate.of(2027, 1, 15)
        val viewModel = subscribedViewModel()
        assertEquals(PaymentStatus.Unpaid, (viewModel.uiState.value.content as DetailContent.Loaded).status)

        today.value = LocalDate.of(2027, 1, 16)

        assertEquals(PaymentStatus.Overdue, (viewModel.uiState.value.content as DetailContent.Loaded).status)
    }

    private fun TestScope.subscribedViewModel(): InvoiceDetailViewModel {
        val viewModel = InvoiceDetailViewModel(invoiceId = 7, repository = repository, today = today)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        return viewModel
    }

    private fun assertMarking(state: InvoiceDetailUiState) {
        assertTrue(state.isMarkingPaid)
        assertFalse(state.showMarkPaidDialog)
        assertNull((state.content as DetailContent.Loaded).invoice.paidAt)
    }
}
