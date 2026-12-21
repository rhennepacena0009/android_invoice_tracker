package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.model.AmountError
import io.github.rhennepacena0009.invoicetracker.model.ClientNameError
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormFields
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumberError
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.VoidInfo
import io.github.rhennepacena0009.invoicetracker.testing.FakeInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.editor.EditorLoadState
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorEvent
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class InvoiceEditorViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeInvoiceRepository()
    private val due = LocalDate.of(2027, 1, 15)

    @Test
    fun `a valid new invoice is saved unpaid and the screen closes`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)

        viewModel.fill("inv-001", "Sample Studio", "2500", due)
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        assertTrue(viewModel.uiState.value.isSaved)
        val stored = repository.stored(1)!!
        assertEquals("INV-001", stored.invoiceNumber)
        assertEquals(250_000L, stored.amountCentavos)
        assertTrue(stored.payments.isEmpty())
    }

    @Test
    fun `invalid input shows field errors and never writes`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)

        viewModel.fill("INV-001", " ", "1.001", due)
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        val state = viewModel.uiState.value
        assertEquals(ClientNameError.Required, state.errors.clientName)
        assertEquals(AmountError.TooManyDecimals, state.errors.amount)
        assertEquals(0, repository.writeCount)
        assertFalse(state.isFinished)
    }

    @Test
    fun `editing a field clears only that field's error`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        viewModel.onEvent(InvoiceEditorEvent.AmountChanged("5"))

        val errors = viewModel.uiState.value.errors
        assertNull(errors.amount)
        assertEquals(InvoiceNumberError.Required, errors.invoiceNumber)
    }

    @Test
    fun `a failed save keeps every entry, explains it, and allows retry`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)
        viewModel.fill("INV-001", "Sample Studio", "2500.50", due)
        repository.failWrites = true

        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        val failed = viewModel.uiState.value
        assertTrue(failed.saveFailed)
        assertFalse(failed.isSaving)
        assertEquals(InvoiceFormFields("INV-001", "Sample Studio", "2500.50", due), failed.fields)

        repository.failWrites = false
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(250_050L, repository.stored(1)!!.amountCentavos)
    }

    @Test
    fun `a duplicate number is shown on the number field, not as a generic error`() = runTest {
        repository.seed(invoice(id = 1, number = "INV-001"))
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)
        viewModel.fill("inv-001", "Other", "100", due)

        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        val state = viewModel.uiState.value
        assertEquals(InvoiceNumberError.Duplicate, state.errors.invoiceNumber)
        assertFalse(state.saveFailed)
        assertFalse(state.isSaving)
        assertEquals("inv-001", state.fields.invoiceNumber)
    }

    @Test
    fun `save is disabled while a write is in flight`() = runTest {
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)
        viewModel.fill("INV-001", "Sample Studio", "100", due)

        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked) // double tap
        viewModel.onEvent(InvoiceEditorEvent.AmountChanged("999")) // typing while saving is ignored

        assertTrue(viewModel.uiState.value.isSaving)
        gate.complete(Unit)

        assertEquals(1, repository.writeCount)
        assertEquals(10_000L, repository.stored(1)!!.amountCentavos)
    }

    @Test
    fun `a saved invoice is shown before the screen closes, and can't be saved twice`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)
        viewModel.fill("INV-001", "Sample Studio", "2500", due)
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)
        assertTrue(viewModel.uiState.value.isSaved)
        assertFalse(viewModel.uiState.value.isFinished)

        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)
        viewModel.onEvent(InvoiceEditorEvent.AmountChanged("999"))
        assertEquals(1, repository.writeCount)
        assertEquals("2500", viewModel.uiState.value.fields.amount)

        viewModel.onEvent(InvoiceEditorEvent.SavedShown)
        assertTrue(viewModel.uiState.value.isFinished)
    }

    @Test
    fun `Back while the save is being shown closes at once, without a discard question`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)
        viewModel.fill("INV-001", "Sample Studio", "2500", due)
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        viewModel.onEvent(InvoiceEditorEvent.BackClicked)

        assertFalse(viewModel.uiState.value.showDiscardDialog)
        assertTrue(viewModel.uiState.value.isFinished)
    }

    @Test
    fun `edit mode fills the form once from the stored invoice`() = runTest {
        repository.seed(invoice(id = 5, number = "INV-005", amount = 250_050))
        val viewModel = InvoiceEditorViewModel(invoiceId = 5, repository)

        val loaded = viewModel.uiState.value
        assertEquals(EditorLoadState.Ready, loaded.loadState)
        assertEquals(InvoiceFormFields("INV-005", "Sample Studio", "2500.50", due), loaded.fields)

        viewModel.onEvent(InvoiceEditorEvent.AmountChanged("2750"))
        repository.update(5, InvoiceInput("INV-005", "Changed elsewhere", 1, due)) // a later database change

        assertEquals("2750", viewModel.uiState.value.fields.amount)
        assertEquals("Sample Studio", viewModel.uiState.value.fields.clientName)
    }

    @Test
    fun `saving an edit to an unpaid invoice updates it and closes`() = runTest {
        repository.seed(invoice(id = 5, amount = 250_000))
        val viewModel = InvoiceEditorViewModel(invoiceId = 5, repository)
        viewModel.onEvent(InvoiceEditorEvent.AmountChanged("2750"))

        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(275_000L, repository.stored(5)!!.amountCentavos)
    }

    @Test
    fun `an already paid invoice opens read-only and never writes`() = runTest {
        repository.seed(invoice(id = 5, paidAt = Instant.parse("2026-12-19T03:00:00Z")))
        val viewModel = InvoiceEditorViewModel(invoiceId = 5, repository)

        assertEquals(EditorLoadState.Locked, viewModel.uiState.value.loadState)
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)
        assertEquals(0, repository.writeCount)

        viewModel.onEvent(InvoiceEditorEvent.BackClicked)
        assertTrue(viewModel.uiState.value.isFinished)
    }

    @Test
    fun `a partly paid invoice is locked too`() = runTest {
        repository.seed(invoice(id = 5, amount = 250_000))
        repository.recordPayment(5, 1_000)
        val viewModel = InvoiceEditorViewModel(invoiceId = 5, repository)

        assertEquals(EditorLoadState.Locked, viewModel.uiState.value.loadState)
    }

    @Test
    fun `a draft saved after payment is rejected, stays visible, and can only be left`() = runTest {
        repository.seed(invoice(id = 5, amount = 250_000))
        val viewModel = InvoiceEditorViewModel(invoiceId = 5, repository)
        viewModel.onEvent(InvoiceEditorEvent.AmountChanged("2750"))
        repository.markPaid(5)
        val paid = repository.stored(5)!!

        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)

        val rejected = viewModel.uiState.value
        assertTrue(rejected.rejectedAsLocked)
        assertFalse(rejected.isSaving)
        assertFalse(rejected.isFinished)
        assertEquals("2750", rejected.fields.amount)
        assertEquals(paid, repository.stored(5))
        assertEquals(250_000L, paid.amountCentavos)

        // Nothing more can be typed or saved.
        val writes = repository.writeCount
        viewModel.onEvent(InvoiceEditorEvent.AmountChanged("9"))
        viewModel.onEvent(InvoiceEditorEvent.SaveClicked)
        assertEquals("2750", viewModel.uiState.value.fields.amount)
        assertEquals(writes, repository.writeCount)

        // "Keep editing" would be a false choice, so Back leaves directly.
        viewModel.onEvent(InvoiceEditorEvent.BackClicked)
        assertFalse(viewModel.uiState.value.showDiscardDialog)
        assertTrue(viewModel.uiState.value.isFinished)
    }

    @Test
    fun `editing a missing invoice shows not found`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = 404, repository)

        assertEquals(EditorLoadState.NotFound, viewModel.uiState.value.loadState)
    }

    @Test
    fun `leaving an untouched form closes without asking`() = runTest {
        val viewModel = InvoiceEditorViewModel(invoiceId = null, repository)

        viewModel.onEvent(InvoiceEditorEvent.BackClicked)

        assertTrue(viewModel.uiState.value.isFinished)
        assertFalse(viewModel.uiState.value.showDiscardDialog)
    }

    @Test
    fun `leaving a changed form asks first and discarding writes nothing`() = runTest {
        repository.seed(invoice(id = 5))
        val viewModel = InvoiceEditorViewModel(invoiceId = 5, repository)
        viewModel.onEvent(InvoiceEditorEvent.ClientNameChanged("Someone else"))

        viewModel.onEvent(InvoiceEditorEvent.BackClicked)
        assertTrue(viewModel.uiState.value.showDiscardDialog)
        assertFalse(viewModel.uiState.value.isFinished)

        viewModel.onEvent(InvoiceEditorEvent.DiscardDismissed)
        assertFalse(viewModel.uiState.value.showDiscardDialog)
        assertEquals("Someone else", viewModel.uiState.value.fields.clientName)

        viewModel.onEvent(InvoiceEditorEvent.BackClicked)
        viewModel.onEvent(InvoiceEditorEvent.DiscardConfirmed)
        assertTrue(viewModel.uiState.value.isFinished)
        assertEquals("Sample Studio", repository.stored(5)!!.clientName)
        assertEquals(0, repository.writeCount)
    }

    @Test
    fun `changing a field back to its original value is not an unsaved change`() = runTest {
        repository.seed(invoice(id = 5))
        val viewModel = InvoiceEditorViewModel(invoiceId = 5, repository)

        viewModel.onEvent(InvoiceEditorEvent.ClientNameChanged("X"))
        viewModel.onEvent(InvoiceEditorEvent.ClientNameChanged("Sample Studio"))

        assertFalse(viewModel.uiState.value.hasUnsavedChanges)
    }

    private fun InvoiceEditorViewModel.fill(number: String, client: String, amount: String, dueDate: LocalDate) {
        onEvent(InvoiceEditorEvent.InvoiceNumberChanged(number))
        onEvent(InvoiceEditorEvent.ClientNameChanged(client))
        onEvent(InvoiceEditorEvent.AmountChanged(amount))
        onEvent(InvoiceEditorEvent.DueDateSelected(dueDate))
    }

    private fun invoice(
        id: Long,
        number: String = "INV-00$id",
        amount: Long = 250_000,
        paidAt: Instant? = null,
    ) = Invoice(id, number, "Sample Studio", amount, due, payments = listOfNotNull(paidAt?.let { Payment(1, amount, it) }))

    @Test
    fun `a void invoice opens as void, not as locked by a payment`() = runTest {
        repository.seed(invoice(id = 6).copy(voided = VoidInfo(Instant.EPOCH, "Duplicate")))
        val viewModel = InvoiceEditorViewModel(invoiceId = 6, repository)

        assertEquals(EditorLoadState.Void, viewModel.uiState.value.loadState)
    }
}
