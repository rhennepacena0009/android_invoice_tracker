package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.testing.FakeInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.detail.DetailContent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailEvent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailViewModel
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentAmountError
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentDialog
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
    private val unpaid = Invoice(7, "INV-007", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15))
    private var requestCounter = 0

    @Test
    fun `shows the stored invoice`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        assertEquals(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid), viewModel.uiState.value.content)
        assertTrue(viewModel.uiState.value.canRecordPayment)
    }

    @Test
    fun `a missing invoice shows not found`() = runTest {
        val viewModel = subscribedViewModel()

        assertEquals(DetailContent.NotFound, viewModel.uiState.value.content)
        assertFalse(viewModel.uiState.value.canRecordPayment)
    }

    @Test
    fun `mark paid asks first, then records exactly the remaining balance`() = runTest {
        repository.seed(unpaid.copy(payments = listOf(Payment(1, 50_000, paymentTime))))
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        assertTrue(viewModel.uiState.value.dialog is PaymentDialog.MarkPaid)
        assertEquals(0, repository.writeCount)

        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)

        val state = viewModel.uiState.value
        val invoice = (state.content as DetailContent.Loaded).invoice
        assertEquals(listOf(50_000L, 200_050L), invoice.payments.map { it.amountCentavos })
        assertEquals(PaymentStatus.Paid, (state.content as DetailContent.Loaded).status)
        assertNull(state.dialog)
        assertFalse(state.isRecording)
        assertFalse(state.canRecordPayment)
    }

    @Test
    fun `a partial payment is recorded and leaves the rest owed`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        viewModel.onEvent(InvoiceDetailEvent.PaymentAmountChanged("1000.05"))
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)

        val loaded = viewModel.uiState.value.content as DetailContent.Loaded
        assertEquals(100_005L, loaded.invoice.paidCentavos)
        assertEquals(150_045L, loaded.invoice.balanceCentavos)
        assertEquals(PaymentStatus.PartiallyPaid, loaded.status)
        assertNull(viewModel.uiState.value.dialog)
        assertTrue(viewModel.uiState.value.canRecordPayment)
    }

    @Test
    fun `invalid amounts and overpayments are explained and never written`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()
        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        fun errorFor(amount: String): PaymentAmountError? {
            viewModel.onEvent(InvoiceDetailEvent.PaymentAmountChanged(amount))
            viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)
            return (viewModel.uiState.value.dialog as PaymentDialog.RecordPayment).error
        }

        assertEquals(PaymentAmountError.Required, errorFor(" "))
        assertEquals(PaymentAmountError.InvalidFormat, errorFor("1,000"))
        assertEquals(PaymentAmountError.TooManyDecimals, errorFor("10.005"))
        assertEquals(PaymentAmountError.NotPositive, errorFor("0.00"))
        assertEquals(PaymentAmountError.ExceedsBalance, errorFor("2500.51")) // one centavo over
        assertEquals(PaymentAmountError.ExceedsBalance, errorFor("99999999999999999999"))
        assertEquals(0, repository.writeCount)

        // Exactly the balance is allowed, and settles the invoice.
        viewModel.onEvent(InvoiceDetailEvent.PaymentAmountChanged("2500.50"))
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)
        assertEquals(PaymentStatus.Paid, (viewModel.uiState.value.content as DetailContent.Loaded).status)
    }

    @Test
    fun `cancelling the dialog writes nothing`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.PaymentDismissed)

        assertNull(viewModel.uiState.value.dialog)
        assertTrue(repository.stored(7)!!.payments.isEmpty())
        assertEquals(0, repository.writeCount)
    }

    @Test
    fun `while recording, nothing changes yet and repeat taps do nothing`() = runTest {
        repository.seed(unpaid)
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)
        // A double tap on the dialog, then on the screen's buttons.
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)

        // No optimistic update: still unpaid until storage answers.
        val busy = viewModel.uiState.value
        assertTrue(busy.isRecording)
        assertEquals(PaymentStatus.Unpaid, (busy.content as DetailContent.Loaded).status)

        gate.complete(Unit)

        assertEquals(PaymentStatus.Paid, (viewModel.uiState.value.content as DetailContent.Loaded).status)
        assertEquals(listOf(250_050L), repository.stored(7)!!.payments.map { it.amountCentavos })
        assertEquals(listOf("request-1"), repository.paymentRequestIds)
    }

    @Test
    fun `a failed write keeps the dialog and retries with the same request, so it can't record twice`() = runTest {
        repository.seed(unpaid)
        repository.failWrites = true
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        viewModel.onEvent(InvoiceDetailEvent.PaymentAmountChanged("500"))
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)

        var state = viewModel.uiState.value
        assertTrue(state.paymentFailed)
        assertFalse(state.isRecording)
        assertEquals("500", (state.dialog as PaymentDialog.RecordPayment).amount)
        assertTrue(repository.stored(7)!!.payments.isEmpty())

        repository.failWrites = false
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)

        state = viewModel.uiState.value
        assertFalse(state.paymentFailed)
        assertEquals(50_000L, (state.content as DetailContent.Loaded).invoice.paidCentavos)
        // In the fake, the failed attempt never reaches storage, so only the retry is recorded.
        assertEquals(listOf("request-1"), repository.paymentRequestIds)
    }

    @Test
    fun `a payment that no longer fits the balance asks again instead of overpaying`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()
        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        viewModel.onEvent(InvoiceDetailEvent.PaymentAmountChanged("2000"))
        // Another screen records a payment while this dialog is open.
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)
        repository.writeGate = null
        repository.recordPayment(7, 100_000, requestId = "other-screen")
        gate.complete(Unit)

        val dialog = viewModel.uiState.value.dialog as PaymentDialog.RecordPayment
        assertEquals(PaymentAmountError.ExceedsBalance, dialog.error)
        assertEquals(listOf(100_000L), repository.stored(7)!!.payments.map { it.amountCentavos })
    }

    @Test
    fun `a paid invoice never offers payment again`() = runTest {
        val firstPayment = Instant.parse("2026-12-01T00:00:00Z")
        repository.seed(unpaid.copy(payments = listOf(Payment(1, 250_050, firstPayment))))
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)

        assertNull(viewModel.uiState.value.dialog)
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
    fun `an open invoice turns overdue the day after its due date, even when partly paid`() = runTest {
        repository.seed(unpaid.copy(payments = listOf(Payment(1, 1_000, paymentTime)))) // due Jan 15
        today.value = LocalDate.of(2027, 1, 15)
        val viewModel = subscribedViewModel()
        assertEquals(PaymentStatus.PartiallyPaid, (viewModel.uiState.value.content as DetailContent.Loaded).status)

        today.value = LocalDate.of(2027, 1, 16)

        assertEquals(PaymentStatus.Overdue, (viewModel.uiState.value.content as DetailContent.Loaded).status)
    }

    private fun TestScope.subscribedViewModel(): InvoiceDetailViewModel {
        val viewModel = InvoiceDetailViewModel(7, repository, today, newRequestId = { "request-${++requestCounter}" })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        return viewModel
    }
}
