package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import io.github.rhennepacena0009.invoicetracker.model.PaymentReversal
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.model.VoidInfo
import io.github.rhennepacena0009.invoicetracker.testing.FakeInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.detail.DetailContent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailEvent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailViewModel
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentDialog
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentDetailsInput
import io.github.rhennepacena0009.invoicetracker.ui.detail.ReversalDialog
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

/** Payment details, reversing a payment and voiding, as the detail screen drives them. */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceCorrectionsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val now = Instant.parse("2026-12-19T03:00:00Z")
    private val repository = FakeInvoiceRepository(now = now)
    private val today = MutableStateFlow(LocalDate.of(2027, 1, 1))
    private val unpaid = Invoice(7, "INV-007", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15))
    private val partlyPaid = unpaid.copy(payments = listOf(Payment(1, 50_000, now, PaymentMethod.Cash)))
    private var requestCounter = 0

    @Test
    fun `the method, reference and note go with the payment, trimmed`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        viewModel.onEvent(InvoiceDetailEvent.PaymentAmountChanged("1000"))
        viewModel.onEvent(InvoiceDetailEvent.PaymentMethodSelected(PaymentMethod.BankTransfer))
        viewModel.onEvent(InvoiceDetailEvent.PaymentReferenceChanged("  TRX-42  "))
        viewModel.onEvent(InvoiceDetailEvent.PaymentNoteChanged("Deposit"))
        viewModel.onEvent(InvoiceDetailEvent.PaymentConfirmed)

        val payment = repository.stored(7)!!.payments.single()
        assertEquals(Payment(1, 100_000, now, PaymentMethod.BankTransfer, "TRX-42", "Deposit"), payment)
    }

    @Test
    fun `tapping the selected method again clears it, and long text is capped as typed`() = runTest {
        repository.seed(unpaid)
        val viewModel = subscribedViewModel()
        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)

        viewModel.onEvent(InvoiceDetailEvent.PaymentMethodSelected(PaymentMethod.GCash))
        viewModel.onEvent(InvoiceDetailEvent.PaymentMethodSelected(null))
        viewModel.onEvent(InvoiceDetailEvent.PaymentReferenceChanged("x".repeat(100)))

        val details = viewModel.uiState.value.dialog!!.details
        assertEquals(PaymentDetailsInput(method = null, reference = "x".repeat(60)), details)
    }

    @Test
    fun `reversing asks for a reason, then keeps the payment in the history as reversed`() = runTest {
        repository.seed(partlyPaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.ReversePaymentClicked(1))
        assertEquals(ReversalDialog(paymentId = 1, requestId = "request-1"), viewModel.uiState.value.reversal)

        viewModel.onEvent(InvoiceDetailEvent.ReversalConfirmed)
        assertTrue(viewModel.uiState.value.reversal!!.reasonMissing)
        assertEquals(0, repository.writeCount)

        viewModel.onEvent(InvoiceDetailEvent.ReversalReasonChanged("Typed on the wrong invoice"))
        viewModel.onEvent(InvoiceDetailEvent.ReversalConfirmed)

        val state = viewModel.uiState.value
        assertNull(state.reversal)
        val invoice = (state.content as DetailContent.Loaded).invoice
        assertEquals(PaymentReversal(now, "Typed on the wrong invoice"), invoice.payments.single().reversal)
        assertEquals(0L, invoice.paidCentavos)
        assertEquals(PaymentStatus.Unpaid, (state.content as DetailContent.Loaded).status)
    }

    @Test
    fun `a failed reversal keeps the dialog, and the retry reuses its request ID`() = runTest {
        repository.seed(partlyPaid)
        val viewModel = subscribedViewModel()
        viewModel.onEvent(InvoiceDetailEvent.ReversePaymentClicked(1))
        viewModel.onEvent(InvoiceDetailEvent.ReversalReasonChanged("Bounced cheque"))

        repository.failWrites = true
        viewModel.onEvent(InvoiceDetailEvent.ReversalConfirmed)
        val failed = viewModel.uiState.value.reversal!!
        assertTrue(failed.failed)
        assertEquals("request-1", failed.requestId)
        assertTrue(repository.stored(7)!!.payments.single().isActive)

        repository.failWrites = false
        viewModel.onEvent(InvoiceDetailEvent.ReversalConfirmed)

        assertNull(viewModel.uiState.value.reversal)
        assertEquals(listOf("request-1"), repository.reversalRequestIds) // the write that got through
        assertFalse(repository.stored(7)!!.payments.single().isActive)
    }

    @Test
    fun `an already reversed payment can't be reversed again`() = runTest {
        repository.seed(partlyPaid.copy(payments = listOf(partlyPaid.payments.single().copy(reversal = PaymentReversal(now, "Typo")))))
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.ReversePaymentClicked(1))

        assertNull(viewModel.uiState.value.reversal)
    }

    @Test
    fun `void is explained but refused while a payment counts, and done once it is reversed`() = runTest {
        repository.seed(partlyPaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.VoidClicked)
        viewModel.onEvent(InvoiceDetailEvent.VoidReasonChanged("Cancelled order"))
        viewModel.onEvent(InvoiceDetailEvent.VoidConfirmed)
        assertNull(repository.stored(7)!!.voided)
        viewModel.onEvent(InvoiceDetailEvent.VoidDismissed)

        viewModel.onEvent(InvoiceDetailEvent.ReversePaymentClicked(1))
        viewModel.onEvent(InvoiceDetailEvent.ReversalReasonChanged("Refunded"))
        viewModel.onEvent(InvoiceDetailEvent.ReversalConfirmed)
        viewModel.onEvent(InvoiceDetailEvent.VoidClicked)
        viewModel.onEvent(InvoiceDetailEvent.VoidConfirmed)
        assertTrue(viewModel.uiState.value.voidDialog!!.reasonMissing)
        viewModel.onEvent(InvoiceDetailEvent.VoidReasonChanged("Cancelled order"))
        viewModel.onEvent(InvoiceDetailEvent.VoidConfirmed)

        val state = viewModel.uiState.value
        assertNull(state.voidDialog)
        val loaded = state.content as DetailContent.Loaded
        assertEquals(VoidInfo(now, "Cancelled order"), loaded.invoice.voided)
        assertEquals(PaymentStatus.Void, loaded.status)
        assertFalse(state.canRecordPayment || state.canOfferVoid || state.canReverse)
    }

    @Test
    fun `a void invoice offers no payment, reversal or second void`() = runTest {
        repository.seed(unpaid.copy(voided = VoidInfo(now, "Duplicate")))
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.MarkPaidClicked)
        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        viewModel.onEvent(InvoiceDetailEvent.VoidClicked)

        val state = viewModel.uiState.value
        assertNull(state.dialog)
        assertNull(state.voidDialog)
        assertEquals(0, repository.writeCount)
    }

    @Test
    fun `only one dialog is open at a time`() = runTest {
        repository.seed(partlyPaid)
        val viewModel = subscribedViewModel()

        viewModel.onEvent(InvoiceDetailEvent.RecordPaymentClicked)
        viewModel.onEvent(InvoiceDetailEvent.ReversePaymentClicked(1))
        viewModel.onEvent(InvoiceDetailEvent.VoidClicked)

        val state = viewModel.uiState.value
        assertTrue(state.dialog is PaymentDialog.RecordPayment)
        assertNull(state.reversal)
        assertNull(state.voidDialog)
    }

    private fun TestScope.subscribedViewModel(): InvoiceDetailViewModel {
        val viewModel = InvoiceDetailViewModel(7, repository, today, newRequestId = { "request-${++requestCounter}" })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        return viewModel
    }
}
