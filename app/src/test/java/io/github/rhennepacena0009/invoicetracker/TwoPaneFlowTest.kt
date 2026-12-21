package io.github.rhennepacena0009.invoicetracker

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

/** List and detail side by side on a tablet-sized window, then folded down to a phone. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1280dp-h800dp-land")
class TwoPaneFlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val repository
        get() = ApplicationProvider.getApplicationContext<InvoiceTrackerApplication>().container.invoiceRepository

    @Test
    fun `selecting rows updates the detail pane, and mark paid updates both panes`() {
        val first = create("INV-001", "Sample Studio", 250_000)
        val second = create("INV-002", "Example Bakery", 99_950)
        compose.onNodeWithText(PLACEHOLDER).assertIsDisplayed()

        compose.waitUntilAtLeastOneExists(row("Sample Studio"), TIMEOUT)
        compose.onNode(row("Sample Studio")).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Mark paid"), TIMEOUT)

        // Both panes are visible: the row is highlighted and detail has no Back button.
        compose.onNode(row("Sample Studio")).assertIsDisplayed().assertIsSelected()
        compose.onNode(row("Example Bakery")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()

        // Switching the selection must act on the newly selected invoice, not the first one.
        compose.onNode(row("Example Bakery")).performClick()
        compose.waitUntilAtLeastOneExists(detailField("Client", "Example Bakery"), TIMEOUT)
        compose.onNode(row("Example Bakery")).assertIsSelected()
        compose.onNodeWithText("Mark paid").performClick()
        compose.onNode(hasText("Mark paid") and hasAnyAncestor(isDialog())).performClick()

        compose.waitUntilAtLeastOneExists(hasText("Paid on"), TIMEOUT)
        compose.waitUntilAtLeastOneExists(row("Example Bakery") and hasText("Paid"), TIMEOUT)
        compose.onNode(row("Sample Studio") and hasText("Unpaid")).assertExists()
        assertNotNull(runBlocking { repository.getInvoice(second) }!!.paidAt)
        assertNull(runBlocking { repository.getInvoice(first) }!!.paidAt)
    }

    @Test
    fun `folding to a narrow window keeps the open invoice, and Back returns to the list`() {
        create("INV-001", "Sample Studio", 250_000)
        compose.waitUntilAtLeastOneExists(row("Sample Studio"), TIMEOUT)
        compose.onNode(row("Sample Studio")).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Mark paid"), TIMEOUT)

        RuntimeEnvironment.setQualifiers("w360dp-h800dp-port")
        compose.activityRule.scenario.recreate()

        compose.waitUntilAtLeastOneExists(detailField("Client", "Sample Studio"), TIMEOUT)
        compose.onNodeWithText("Invoices").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntilAtLeastOneExists(row("Sample Studio"), TIMEOUT)
        compose.onNodeWithText("Invoices").assertIsDisplayed()
    }

    private fun create(number: String, client: String, centavos: Long): Long = runBlocking {
        (repository.create(InvoiceInput(number, client, centavos, LocalDate.now().plusMonths(1))) as SaveResult.Saved).id
    }

    private fun row(client: String) = hasText(client) and hasClickAction()

    private fun detailField(label: String, value: String) = hasText(label) and hasText(value)

    private companion object {
        const val TIMEOUT = 5_000L
        const val PLACEHOLDER = "Select an invoice to see its details."
    }
}
