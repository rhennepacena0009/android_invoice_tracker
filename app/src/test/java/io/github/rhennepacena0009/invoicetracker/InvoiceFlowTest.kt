package io.github.rhennepacena0009.invoicetracker

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * The whole app on a real Room database: list → detail → Mark Paid → edit → back to the list.
 * Uses fictional data only.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class InvoiceFlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val repository
        get() = ApplicationProvider.getApplicationContext<InvoiceTrackerApplication>().container.invoiceRepository

    @Test
    fun `mark paid survives an edit and shows on the list`() {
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

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
