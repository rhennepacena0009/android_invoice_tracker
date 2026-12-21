package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.ui.detail.DetailContent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailEvent
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailScreen
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailUiState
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

    private val unpaid = Invoice(7, "INV-007", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15), paidAt = null)

    @Test
    fun `an unpaid invoice shows its fields and the mark paid action`() {
        val events = render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid)))

        compose.onNodeWithText("INV-007").assertIsDisplayed()
        compose.onNodeWithText("Unpaid").assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit invoice").assertIsEnabled()
        compose.onNodeWithText("₱2,500.50").assertIsDisplayed()
        compose.onNodeWithText("Jan 15, 2027").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mark paid").performScrollTo().performClick()

        assertEquals(listOf<InvoiceDetailEvent>(InvoiceDetailEvent.MarkPaidClicked), events)
    }

    @Test
    fun `a paid invoice says so in text and offers neither mark paid nor edit`() {
        // Midday UTC, so the calendar day is the same in every time zone the test might run in.
        val paid = unpaid.copy(paidAt = Instant.parse("2027-01-10T12:00:00Z"))
        render(InvoiceDetailUiState(DetailContent.Loaded(paid, PaymentStatus.Paid)))

        compose.onNodeWithText("Paid").assertIsDisplayed()
        compose.onNodeWithText("Jan 10, 2027").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mark paid").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit invoice").assertDoesNotExist()
    }

    @Test
    fun `an overdue invoice says so and can still be marked paid`() {
        render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Overdue)))

        compose.onNodeWithText("Overdue").assertIsDisplayed()
        compose.onNodeWithText("Unpaid").assertDoesNotExist()
        compose.onNodeWithText("Mark paid").performScrollTo().assertIsEnabled()
    }

    @Test
    fun `the confirm dialog names the invoice`() {
        val events = render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid), showMarkPaidDialog = true))

        compose.onNodeWithText("Mark INV-007 as paid?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf<InvoiceDetailEvent>(InvoiceDetailEvent.MarkPaidDismissed), events)
    }

    @Test
    fun `while marking, mark paid and edit are disabled`() {
        render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid), isMarkingPaid = true))
        compose.onNode(hasText("Marking paid…") and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithContentDescription("Edit invoice").assertIsNotEnabled()
    }

    @Test
    fun `a failed mark paid explains that nothing changed`() {
        render(InvoiceDetailUiState(DetailContent.Loaded(unpaid, PaymentStatus.Unpaid), markPaidFailed = true))

        compose.onNodeWithText("Couldn't mark this invoice paid. Nothing changed, so you can try again.")
            .performScrollTo()
            .assertIsDisplayed()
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
