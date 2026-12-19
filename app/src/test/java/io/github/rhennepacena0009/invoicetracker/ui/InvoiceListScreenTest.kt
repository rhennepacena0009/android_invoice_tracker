package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListScreen
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListUiState
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class InvoiceListScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `empty state explains how to start and offers New invoice`() {
        var newInvoiceClicks = 0
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                InvoiceListScreen(InvoiceListUiState.Empty, onEvent = {}, onNewInvoice = { newInvoiceClicks++ }, onInvoiceClick = {})
            }
        }

        compose.onNodeWithText("No invoices yet").assertIsDisplayed()
        compose.onNodeWithText("New invoice", useUnmergedTree = true).performClick()

        assertEquals(1, newInvoiceClicks)
    }

    @Test
    fun `tapping a row opens that invoice's id`() {
        val opened = mutableListOf<Long>()
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                InvoiceListScreen(
                    state = InvoiceListUiState.Content(
                        listOf(
                            InvoiceSummary(7, "INV-007", "Sample Studio", 250_000, LocalDate.of(2027, 1, 15), isPaid = false),
                            InvoiceSummary(9, "INV-009", "Example Bakery", 99_950, LocalDate.of(2027, 2, 1), isPaid = true),
                        ),
                    ),
                    onEvent = {},
                    onNewInvoice = {},
                    onInvoiceClick = { opened += it },
                )
            }
        }

        compose.onNodeWithText("Example Bakery").performClick()

        assertEquals(listOf(9L), opened)
    }

    @Test
    fun `each row spells out amount and payment status`() {
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                InvoiceListScreen(
                    state = InvoiceListUiState.Content(
                        listOf(InvoiceSummary(1, "INV-001", "Sample Studio", 275_000, LocalDate.of(2027, 1, 15), isPaid = true)),
                    ),
                    onEvent = {},
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }

        compose.onNodeWithText("₱2,750.00").assertIsDisplayed()
        compose.onNodeWithText("Paid").assertIsDisplayed()
        compose.onNodeWithText("INV-001").assertExists()
    }
}
