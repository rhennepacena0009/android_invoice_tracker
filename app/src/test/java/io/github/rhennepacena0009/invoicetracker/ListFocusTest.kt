package io.github.rhennepacena0009.invoicetracker

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Coming back to the list must not put the cursor in the search box: on a phone that opens the
 * keyboard over the list, and a tap meant for a row lands on a key instead.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h740dp-port")
class ListFocusTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val repository
        get() = ApplicationProvider.getApplicationContext<InvoiceTrackerApplication>().container.invoiceRepository

    /** The search box only shows once there is an invoice to search. */
    private fun showListWithAnInvoice() {
        runBlocking { repository.create(InvoiceInput("INV-001", "Sample Studio", 250_000, LocalDate.now().plusMonths(1))) }
        compose.waitUntilAtLeastOneExists(hasText("Sample Studio"), TIMEOUT)
    }

    @Test
    fun `coming back from another screen leaves the search box unfocused`() {
        showListWithAnInvoice()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Backup and restore").performClick()
        compose.waitUntilDoesNotExist(hasText(LIST_TITLE), TIMEOUT)

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        compose.waitUntilAtLeastOneExists(hasText("Sample Studio"), TIMEOUT)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertExists()
        compose.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()
    }

    @Test
    fun `tapping the search box still focuses it`() {
        showListWithAnInvoice()
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    private companion object {
        const val LIST_TITLE = "Invoices"
        const val TIMEOUT = 5_000L
    }
}
