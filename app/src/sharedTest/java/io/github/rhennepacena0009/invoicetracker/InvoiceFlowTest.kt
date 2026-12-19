package io.github.rhennepacena0009.invoicetracker

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

/**
 * The whole app on a real Room database: list → detail → Mark Paid → edit → back to the list.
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
    fun markPaidSurvivesAnEditAndShowsOnTheList() {
        val id = runBlocking {
            repository.create(InvoiceInput("inv-100", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15)))
        }.let { (it as SaveResult.Saved).id }

        // List → detail
        compose.waitUntilAtLeastOneExists(hasText("Sample Studio"), TIMEOUT)
        compose.onNodeWithText("Sample Studio").performClick()
        compose.waitUntilAtLeastOneExists(hasText("INV-100"), TIMEOUT)

        // Mark Paid, confirmed in the dialog
        compose.onNodeWithText("Mark paid").performScrollTo().performClick()
        compose.onNode(hasText("Mark paid") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Paid on"), TIMEOUT)
        val paidAt = runBlocking { repository.getInvoice(id) }!!.paidAt
        assertNotNull(paidAt)

        // Edit the paid invoice; payment time must not change
        compose.onNodeWithContentDescription("Edit invoice").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Sample Studio") and hasSetTextAction(), TIMEOUT)
        compose.onNode(hasText("Sample Studio") and hasSetTextAction()).performTextReplacement("Renamed Studio")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Renamed Studio"), TIMEOUT)
        compose.onNodeWithText("Paid on").assertExists()
        assertEquals(paidAt, runBlocking { repository.getInvoice(id) }!!.paidAt)

        // Back to the list, which shows the new name and Paid as text
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Invoices"), TIMEOUT)
        compose.onNodeWithText("Renamed Studio").assertExists()
        compose.onNodeWithText("Paid").assertExists()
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

        compose.waitUntilAtLeastOneExists(hasText("INV-001"), TIMEOUT)
        val stored = runBlocking { repository.observeInvoices().first() }.single()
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

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
