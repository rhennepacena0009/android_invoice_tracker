package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import io.github.rhennepacena0009.invoicetracker.model.PaymentReversal
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.model.VoidInfo
import io.github.rhennepacena0009.invoicetracker.ui.detail.DetailContent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailEvent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailScreen
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailUiState
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentDetailsInput
import io.github.rhennepacena0009.invoicetracker.ui.detail.PaymentDialog
import io.github.rhennepacena0009.invoicetracker.ui.detail.ReversalDialog
import io.github.rhennepacena0009.invoicetracker.ui.detail.VoidDialog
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
class InvoiceCorrectionsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    // Midday UTC, so the calendar day is the same in every time zone the test might run in.
    private val jan5 = Instant.parse("2027-01-05T12:00:00Z")
    private val jan6 = Instant.parse("2027-01-06T12:00:00Z")
    private val unpaid = Invoice(7, "INV-007", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15))
    private val withHistory = unpaid.copy(
        payments = listOf(
            Payment(1, 100_000, jan5, PaymentMethod.GCash, "REF-123", "First half"),
            Payment(2, 5_000, jan5, reversal = PaymentReversal(jan6, "Typed twice")),
        ),
    )

    @Test
    fun `the history shows how each payment was made and which were reversed`() {
        val events = render(InvoiceDetailUiState(DetailContent.Loaded(withHistory, PaymentStatus.PartiallyPaid)))

        compose.onNodeWithText("GCash · REF-123").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("First half").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Reversed Jan 6, 2027: Typed twice").performScrollTo().assertIsDisplayed()
        // The reversed ₱50.00 doesn't count: only ₱1,000.00 is paid.
        compose.onNode(hasText("Paid so far") and hasText("₱1,000.00")).performScrollTo().assertIsDisplayed()

        // Only the active payment can be reversed.
        compose.onNodeWithContentDescription("Reverse the Jan 5, 2027 payment of ₱1,000.00").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Reverse the Jan 5, 2027 payment of ₱50.00").assertDoesNotExist()
        assertEquals(listOf(InvoiceDetailEvent.ReversePaymentClicked(1)), events)
    }

    @Test
    fun `the reversal dialog says what happens and asks for a reason`() {
        val state = InvoiceDetailUiState(
            DetailContent.Loaded(withHistory, PaymentStatus.PartiallyPaid),
            reversal = ReversalDialog(paymentId = 1, requestId = "r", reasonMissing = true),
        )
        val events = render(state)

        compose.onNodeWithText(
            "Use this only for a payment entered by mistake. The ₱1,000.00 recorded on Jan 5, 2027 stays in the history, " +
                "marked reversed, and no longer counts as paid.",
        ).assertIsDisplayed()
        compose.onNodeWithText("Enter a reason.").assertIsDisplayed()
        compose.onNodeWithText("Reverse payment").performClick()

        assertEquals(listOf(InvoiceDetailEvent.ReversalConfirmed), events)
    }

    @Test
    fun `the payment dialog offers methods, a reference and a note`() {
        val state = InvoiceDetailUiState(
            DetailContent.Loaded(unpaid, PaymentStatus.Unpaid),
            dialog = PaymentDialog.MarkPaid("r", PaymentDetailsInput(method = PaymentMethod.Maya)),
        )
        val events = render(state)

        compose.onNodeWithText("Paid by (optional)").assertIsDisplayed()
        compose.onNodeWithText("Reference no. (optional)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Note (optional)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Maya").performClick() // selected: tapping clears it
        compose.onNodeWithText("Cash").performClick()

        assertEquals(
            listOf(InvoiceDetailEvent.PaymentMethodSelected(null), InvoiceDetailEvent.PaymentMethodSelected(PaymentMethod.Cash)),
            events,
        )
    }

    @Test
    fun `a void invoice shows when and why, and offers no actions`() {
        val void = unpaid.copy(voided = VoidInfo(jan6, "Duplicate of INV-006"))
        render(InvoiceDetailUiState(DetailContent.Loaded(void, PaymentStatus.Void)))

        compose.onNodeWithText("Void").assertIsDisplayed()
        compose.onNode(hasText("Voided on") and hasText("Jan 6, 2027")).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Reason") and hasText("Duplicate of INV-006")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("This invoice is void. It no longer counts as owed and can't be edited.").performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Mark paid").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit invoice").assertDoesNotExist()
        compose.onNodeWithContentDescription("More options").assertDoesNotExist()
    }

    @Test
    fun `void is in the menu, and with payments on the invoice it explains instead`() {
        val events = render(
            InvoiceDetailUiState(DetailContent.Loaded(withHistory, PaymentStatus.PartiallyPaid), voidDialog = VoidDialog()),
        )

        compose.onNodeWithText("INV-007 has payments on it. Reverse them first, then void the invoice.").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        assertEquals(listOf(InvoiceDetailEvent.VoidDismissed), events)
    }

    @Test
    fun `void is offered from the menu`() {
        val events = render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid)))

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Void invoice").performClick()

        assertEquals(listOf(InvoiceDetailEvent.VoidClicked), events)
    }

    @Test
    fun `void asks for a reason and warns it is final`() {
        val events = render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid), voidDialog = VoidDialog()))

        compose.onNodeWithText(
            "A void invoice stays in your records under its number but no longer counts as owed. Voiding can't be undone.",
        ).assertIsDisplayed()
        compose.onNodeWithText("Reason").assertIsDisplayed()
        compose.onNodeWithText("Void invoice").performClick()

        assertEquals(listOf(InvoiceDetailEvent.VoidConfirmed), events)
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
