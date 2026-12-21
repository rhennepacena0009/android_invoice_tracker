package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceFilter
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListEvent
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListScreen
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListUiState
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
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
                    state = content(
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

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Example Bakery"))
        compose.onNodeWithText("Example Bakery").performClick()

        assertEquals(listOf(9L), opened)
    }

    @Test
    fun `each row spells out amount and payment status`() {
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                InvoiceListScreen(
                    state = content(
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

    @Test
    fun `invoices are grouped under the month they are due`() {
        val invoices = listOf(
            InvoiceSummary(1, "INV-001", "Sample Studio", 250_000, LocalDate.of(2027, 1, 15), isPaid = false),
            InvoiceSummary(2, "INV-002", "Example Bakery", 99_950, LocalDate.of(2027, 1, 31), isPaid = true),
            InvoiceSummary(3, "INV-003", "Demo Hardware", 10_000, LocalDate.of(2027, 2, 1), isPaid = false),
        )
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(invoices), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onAllNodesWithText("Due January 2027").assertCountEquals(1)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Due February 2027"))
        compose.onNodeWithText("Due February 2027").assertExists()
    }

    @Test
    fun `the New invoice button keeps its name after it shrinks to an icon`() {
        var newInvoiceClicks = 0
        val invoices = (1L..30L).map {
            InvoiceSummary(it, "INV-$it", "Client $it", 10_000, LocalDate.of(2027, 1, 1).plusDays(it), isPaid = false)
        }
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    state = content(invoices),
                    onEvent = {},
                    onNewInvoice = { newInvoiceClicks++ },
                    onInvoiceClick = {},
                )
            }
        }

        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        compose.onNodeWithContentDescription("New invoice").performClick()

        assertEquals(1, newInvoiceClicks)
    }

    @Test
    fun `the summary adds up only unpaid invoices, without overflowing`() {
        val due = LocalDate.of(2027, 1, 15)
        val invoices = listOf(
            InvoiceSummary(1, "INV-001", "Sample Studio", Long.MAX_VALUE, due, isPaid = false),
            InvoiceSummary(2, "INV-002", "Example Bakery", Long.MAX_VALUE, due, isPaid = false),
            InvoiceSummary(3, "INV-003", "Demo Hardware", 10_000, due, isPaid = true),
        )
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(invoices), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onNode(hasText("Total unpaid") and hasText("₱184,467,440,737,095,516.14") and hasText("2 of 3 invoices"))
            .assertIsDisplayed()
    }

    @Test
    fun `when nothing is owed the summary says so`() {
        val paid = InvoiceSummary(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15), isPaid = true)
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(listOf(paid)), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onNode(hasText("₱0.00") and hasText("Everything is paid")).assertIsDisplayed()
    }

    @Test
    fun `screen readers hear a row's full due date`() {
        val invoice = InvoiceSummary(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15), isPaid = false)
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(listOf(invoice)), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onNode(hasText("Sample Studio") and hasContentDescription("Due Jan 15, 2027")).assertExists()
    }

    @Test
    fun `an unpaid invoice past its due date reads Overdue, in its row and in the summary`() {
        val due = LocalDate.of(2027, 1, 15)
        val invoices = listOf(
            InvoiceSummary(1, "INV-001", "Sample Studio", 10_000, due, isPaid = false),
            InvoiceSummary(2, "INV-002", "Example Bakery", 10_000, due, isPaid = true),
            InvoiceSummary(3, "INV-003", "Demo Hardware", 10_000, due.plusDays(1), isPaid = false),
        )
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(invoices, today = due.plusDays(1)), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onNodeWithText("2 of 3 invoices · 1\u00A0overdue").assertIsDisplayed()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Sample Studio") and hasText("Overdue"))
        list.performScrollToNode(hasText("Example Bakery") and hasText("Paid"))
        list.performScrollToNode(hasText("Demo Hardware") and hasText("Unpaid")) // due today
    }

    @Test
    fun `filter chips show counts, and a newly chosen filter starts at the top`() {
        val invoices = (1L..40L).map {
            InvoiceSummary(it, "INV-$it", "Client $it", 10_000, LocalDate.of(2027, 1, 1).plusDays(it), isPaid = it % 4 == 0L)
        }
        var state by mutableStateOf(content(invoices, filter = InvoiceFilter.Paid))
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    state = state,
                    onEvent = { if (it is InvoiceListEvent.FilterSelected) state = state.copy(filter = it.filter) },
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }
        compose.onNodeWithText("Paid (10)").assertIsSelected()
        compose.onNodeWithText("Total unpaid").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(5)

        compose.onNodeWithText("All (40)").performClick()

        compose.onNodeWithText("All (40)").assertIsSelected()
        compose.onNodeWithText("Total unpaid").assertIsDisplayed()
        compose.onNodeWithText("Unpaid (30)").assertIsNotSelected()
    }

    @Test
    fun `a filter with no matches explains itself and keeps the chips`() {
        val unpaid = InvoiceSummary(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15), isPaid = false)
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    state = content(listOf(unpaid), filter = InvoiceFilter.Paid),
                    onEvent = {},
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }

        compose.onNodeWithText("No paid invoices").assertIsDisplayed()
        compose.onNodeWithText("All (1)").assertIsDisplayed()
    }

    private fun content(
        invoices: List<InvoiceSummary>,
        today: LocalDate = LocalDate.of(2027, 1, 1),
        filter: InvoiceFilter = InvoiceFilter.All,
    ) = InvoiceListUiState.Content(invoices, today, filter)
}
