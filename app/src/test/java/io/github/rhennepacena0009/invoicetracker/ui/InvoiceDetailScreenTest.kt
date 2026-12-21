package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.ui.detail.DetailContent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailEvent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailScreen
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailUiState
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentAmountError
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentDialog
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class InvoiceDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val unpaid = Invoice(7, "INV-007", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15))

    // Midday UTC, so the calendar day is the same in every time zone the test might run in.
    private val partlyPaid = unpaid.copy(payments = listOf(Payment(1, 100_000, Instant.parse("2027-01-05T12:00:00Z"))))

    @Test
    fun `an unpaid invoice shows its fields, both payment actions and an empty history`() {
        val events = render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid)))

        compose.onNodeWithText("INV-007").assertIsDisplayed()
        compose.onNodeWithText("Unpaid").assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit invoice").assertIsEnabled()
        compose.onNodeWithText("₱2,500.50").assertIsDisplayed()
        compose.onNodeWithText("Jan 15, 2027").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("No payments recorded yet.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mark paid").performScrollTo().performClick()
        compose.onNodeWithText("Record partial payment").performScrollTo().performClick()

        assertEquals(listOf(InvoiceDetailEvent.MarkPaidClicked, InvoiceDetailEvent.RecordPaymentClicked), events)
    }

    @Test
    fun `a partly paid invoice shows its balance and history, and is locked against edits`() {
        render(InvoiceDetailUiState(DetailContent.Loaded(partlyPaid, PaymentStatus.PartiallyPaid)))

        compose.onNodeWithText("Partly paid").assertIsDisplayed()
        compose.onNode(hasText("Paid so far") and hasText("₱1,000.00")).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Balance due") and hasText("₱1,500.50")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Details are locked because a payment has been recorded.").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Jan 5, 2027") and hasText("₱1,000.00")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit invoice").assertDoesNotExist()
        compose.onNodeWithText("Mark paid").performScrollTo().assertIsEnabled()
    }

    @Test
    fun `a paid invoice says so in text and offers neither payments nor edit`() {
        val paid = partlyPaid.copy(payments = partlyPaid.payments + Payment(2, 150_050, Instant.parse("2027-01-10T12:00:00Z")))
        render(InvoiceDetailUiState(DetailContent.Loaded(paid, PaymentStatus.Paid)))

        compose.onNodeWithText("Paid").assertIsDisplayed()
        compose.onNode(hasText("Paid on") and hasText("Jan 10, 2027")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Balance due").assertDoesNotExist()
        compose.onNode(hasText("Jan 10, 2027") and hasText("₱1,500.50")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mark paid").assertDoesNotExist()
        compose.onNodeWithText("Record partial payment").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit invoice").assertDoesNotExist()
    }

    @Test
    fun `an overdue invoice says so and can still be paid`() {
        render(InvoiceDetailUiState(DetailContent.Loaded(partlyPaid, PaymentStatus.Overdue)))

        compose.onNodeWithText("Overdue").assertIsDisplayed()
        compose.onNodeWithText("Unpaid").assertDoesNotExist()
        compose.onNodeWithText("Mark paid").performScrollTo().assertIsEnabled()
    }

    @Test
    fun `the mark paid dialog names the invoice and the exact amount it will record`() {
        val events = render(
            InvoiceDetailUiState(DetailContent.Loaded(partlyPaid, PaymentStatus.PartiallyPaid), dialog = PaymentDialog.MarkPaid("r")),
        )

        compose.onNodeWithText("Mark INV-007 as paid?").assertIsDisplayed()
        compose.onNodeWithText("This records the remaining ₱1,500.50 as paid today. Payments can't be undone.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf<InvoiceDetailEvent>(InvoiceDetailEvent.PaymentDismissed), events)
    }

    @Test
    fun `the payment dialog shows the balance, sends typed amounts and explains an overpayment`() {
        val events = render(
            InvoiceDetailUiState(
                DetailContent.Loaded(partlyPaid, PaymentStatus.PartiallyPaid),
                dialog = PaymentDialog.RecordPayment("r", amount = "", error = null),
            ),
        )
        compose.onNodeWithText("Up to ₱1,500.50 is still owed.").assertIsDisplayed()
        compose.onNode(hasText("Amount") and hasSetTextAction()).performTextInput("5")
        compose.onNodeWithText("Record").performClick()

        assertEquals(
            listOf(InvoiceDetailEvent.PaymentAmountChanged("5"), InvoiceDetailEvent.PaymentConfirmed),
            events,
        )
    }

    @Test
    fun `an overpayment error names the most that can be recorded`() {
        render(
            InvoiceDetailUiState(
                DetailContent.Loaded(partlyPaid, PaymentStatus.PartiallyPaid),
                dialog = PaymentDialog.RecordPayment("r", amount = "2000", error = PaymentAmountError.ExceedsBalance),
            ),
        )

        compose.onNodeWithText("Enter at most ₱1,500.50, the balance still owed.").assertIsDisplayed()
    }

    @Test
    fun `while recording, payment actions and edit are disabled`() {
        render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid), isRecording = true))

        compose.onNode(hasText("Recording payment…") and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithText("Record partial payment").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithContentDescription("Edit invoice").assertIsNotEnabled()
    }

    @Test
    fun `a failed payment says it can be retried safely`() {
        render(
            InvoiceDetailUiState(
                DetailContent.Loaded(unpaid, PaymentStatus.Unpaid),
                dialog = PaymentDialog.MarkPaid("r"),
                paymentFailed = true,
            ),
        )

        compose.onNodeWithText("Couldn't record the payment. Try again; it won't be recorded twice.").assertIsDisplayed()
    }

    @Test
    fun `a missing invoice offers a way back`() {
        var wentBack = false
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                InvoiceDetailScreen(InvoiceDetailUiState(DetailContent.NotFound), {}, onEdit = {}, onBack = { wentBack = true })
            }
        }

        compose.onNodeWithText("This invoice isn't available.").assertIsDisplayed()
        compose.onNodeWithText("Back to invoices").performClick()
        assertEquals(true, wentBack)
    }

    private fun render(state: InvoiceDetailUiState): MutableList<InvoiceDetailEvent> {
        val events = mutableListOf<InvoiceDetailEvent>()
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                InvoiceDetailScreen(state = state, onEvent = { events += it }, onEdit = {}, onBack = {})
            }
        }
        return events
    }
}
