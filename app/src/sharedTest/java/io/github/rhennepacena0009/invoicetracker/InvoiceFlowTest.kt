package io.github.rhennepacena0009.invoicetracker

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

/**
 * The whole app on a real Room database: list → detail → edit → Mark Paid → back to the list.
 * Uses fictional data only.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class InvoiceFlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val repository
        get() = ApplicationProvider.getApplicationContext<InvoiceTrackerApplication>().container.invoiceRepository

    @Test
    fun editThenMarkPaidMakesTheInvoiceReadOnlyAndShowsOnTheList() {
        val id = runBlocking {
            repository.create(InvoiceInput("inv-100", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15)))
        }.let { (it as SaveResult.Saved).id }

        // List → detail
        scrollListTo(hasText("Sample Studio"))
        compose.onNodeWithText("Sample Studio").performClick()
        compose.waitUntilAtLeastOneExists(hasText("INV-100"), TIMEOUT)

        // Edit while unpaid
        compose.onNodeWithContentDescription("Edit invoice").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Sample Studio") and hasSetTextAction(), TIMEOUT)
        compose.onNode(hasText("Sample Studio") and hasSetTextAction()).performTextReplacement("Renamed Studio")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Mark paid"), TIMEOUT)
        compose.waitUntilAtLeastOneExists(hasText("Renamed Studio"), TIMEOUT)

        // Mark Paid, confirmed in the dialog; the invoice is then read-only
        compose.onNodeWithText("Mark paid").performScrollTo().performClick()
        compose.onNode(hasText("Mark paid") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Paid on"), TIMEOUT)
        assertNotNull(runBlocking { repository.getInvoice(id) }!!.paidAt)
        compose.onNodeWithContentDescription("Edit invoice").assertDoesNotExist()

        // Back to the list, which shows the new name and Paid as text
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Invoices"), TIMEOUT)
        scrollListTo(hasText("Renamed Studio") and hasText("Paid"))
    }

    @Test
    fun savingADraftAfterPaymentIsRejectedAndKeepsTheStoredInvoice() {
        val id = runBlocking {
            repository.create(InvoiceInput("INV-200", "Sample Studio", 250_000, LocalDate.of(2027, 1, 15)))
        }.let { (it as SaveResult.Saved).id }
        scrollListTo(hasText("Sample Studio"))
        compose.onNodeWithText("Sample Studio").performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Edit invoice"), TIMEOUT)
        compose.onNodeWithContentDescription("Edit invoice").performClick()
        compose.waitUntilAtLeastOneExists(hasText("2500.00") and hasSetTextAction(), TIMEOUT)
        compose.onNode(hasText("2500.00") and hasSetTextAction()).performTextReplacement("2750")

        // Payment is recorded while the draft is open.
        val paid = runBlocking {
            repository.markPaid(id)
            repository.getInvoice(id)
        }!!
        compose.onNodeWithText("Save").performScrollTo().performClick()

        compose.waitUntilAtLeastOneExists(hasText("Your changes weren't saved.", substring = true), TIMEOUT)
        compose.onNodeWithText("2750").assertExists()
        assertNotNull(paid.paidAt)
        assertEquals(250_000L, paid.amountCentavos)
        assertEquals(paid, runBlocking { repository.getInvoice(id) })

        // Back returns to the paid detail, without a discard question.
        compose.onNodeWithText("Back").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Paid on"), TIMEOUT)
        compose.onNode(hasText("Paid so far") and hasText("₱2,500.00")).assertExists()
    }

    @Test
    fun createThroughTheFormKeepTheDraftAcrossRotationAndDiscardWithoutWriting() {
        // Create INV-001 through the real form, including the date picker.
        compose.onNodeWithText("New invoice", useUnmergedTree = true).performClick()
        compose.onNode(hasText("Invoice number") and hasSetTextAction()).performTextInput("inv-001")
        compose.onNode(hasText("Client name") and hasSetTextAction()).performTextInput("Sample Studio")
        compose.onNode(hasText("Amount") and hasSetTextAction()).performTextInput("2500")
        compose.onNodeWithContentDescription("Choose due date").performClick()
        // Day buttons are labeled with the full date, e.g. "Sunday, December 20, 2026".
        compose.onNode(hasText(" 20, ", substring = true) and hasClickAction()).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Save").performScrollTo().performClick()

        scrollListTo(hasText("INV-001"))
        val stored = runBlocking { repository.observeInvoices(YearMonth.now()).first() }.single()
        assertEquals("INV-001", stored.invoiceNumber)
        assertEquals(250_000L, stored.amountCentavos)
        assertEquals(20, stored.dueDate.dayOfMonth)

        // Open it, start editing the amount, then rotate.
        compose.onNodeWithText("Sample Studio").performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Edit invoice"), TIMEOUT)
        compose.onNodeWithContentDescription("Edit invoice").performClick()
        compose.waitUntilAtLeastOneExists(hasText("2500.00") and hasSetTextAction(), TIMEOUT)
        compose.onNode(hasText("2500.00") and hasSetTextAction()).performTextReplacement("2750")

        compose.activityRule.scenario.recreate()

        // The draft lives in the ViewModel, so it is still there after the configuration change.
        compose.waitUntilAtLeastOneExists(hasText("2750") and hasSetTextAction(), TIMEOUT)

        // Back asks first; confirming the discard leaves the stored invoice unchanged.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard changes?").assertExists()
        compose.onNodeWithText("Discard").performClick()
        compose.waitUntilAtLeastOneExists(hasText("₱2,500.00"), TIMEOUT)
        assertEquals(250_000L, runBlocking { repository.getInvoice(stored.id) }!!.amountCentavos)
    }

    /** Waits for the list to load, then scrolls it until a row matching [matcher] is on screen. */
    private fun scrollListTo(matcher: SemanticsMatcher) {
        compose.waitUntil(TIMEOUT) {
            runCatching { compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher) }.isSuccess
        }
    }

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
