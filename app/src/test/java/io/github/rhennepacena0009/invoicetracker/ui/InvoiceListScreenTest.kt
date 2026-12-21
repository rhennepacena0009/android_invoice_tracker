package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceFilter
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceSort
import io.github.rhennepacena0009.invoicetracker.ui.list.ListControls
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
                            row(7, "INV-007", "Sample Studio", 250_000, LocalDate.of(2027, 1, 15), isPaid = false),
                            row(9, "INV-009", "Example Bakery", 99_950, LocalDate.of(2027, 2, 1), isPaid = true),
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
                        listOf(row(1, "INV-001", "Sample Studio", 275_000, LocalDate.of(2027, 1, 15), isPaid = true)),
                    ),
                    onEvent = {},
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }

        scrollTo(hasText("INV-001"))
        compose.onNodeWithText("₱2,750.00").assertIsDisplayed()
        compose.onNodeWithText("Paid").assertIsDisplayed()
        compose.onNodeWithText("INV-001").assertExists()
    }

    @Test
    fun `invoices are grouped under the month they are due`() {
        val invoices = listOf(
            row(1, "INV-001", "Sample Studio", 250_000, LocalDate.of(2027, 1, 15), isPaid = false),
            row(2, "INV-002", "Example Bakery", 99_950, LocalDate.of(2027, 1, 31), isPaid = true),
            row(3, "INV-003", "Demo Hardware", 10_000, LocalDate.of(2027, 2, 1), isPaid = false),
        )
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(invoices), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        scrollTo(hasText("Due January 2027"))
        compose.onAllNodesWithText("Due January 2027").assertCountEquals(1)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Due February 2027"))
        compose.onNodeWithText("Due February 2027").assertExists()
    }

    @Test
    fun `the New invoice button keeps its name after it shrinks to an icon`() {
        var newInvoiceClicks = 0
        val invoices = (1L..30L).map {
            row(it, "INV-$it", "Client $it", 10_000, LocalDate.of(2027, 1, 1).plusDays(it), isPaid = false)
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
    fun `screen readers hear the New invoice button's name once, expanded or shrunk`() {
        val invoices = (1L..30L).map {
            row(it, "INV-$it", "Client $it", 10_000, LocalDate.of(2027, 1, 1).plusDays(it), isPaid = false)
        }
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(state = content(invoices), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }
        val namedOnce = hasClickAction() and
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("New invoice"))

        // Expanded, Material hides the visible label from screen readers, so the button must carry it.
        compose.onNode(namedOnce).assertExists()

        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        compose.onNode(namedOnce).assertExists()
    }

    @Test
    fun `outstanding adds up only unpaid invoices, without overflowing`() {
        val due = LocalDate.of(2027, 1, 15)
        val invoices = listOf(
            row(1, "INV-001", "Sample Studio", Long.MAX_VALUE, due, isPaid = false),
            row(2, "INV-002", "Example Bakery", Long.MAX_VALUE, due, isPaid = false),
            row(3, "INV-003", "Demo Hardware", 10_000, due, isPaid = true),
        )
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(invoices), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onNode(hasText("Outstanding") and hasText("₱184,467,440,737,095,516.14") and hasText("2 unpaid invoices"))
            .assertIsDisplayed()
    }

    @Test
    fun `when nothing is owed the summary says so`() {
        val paid = row(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15), isPaid = true)
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(listOf(paid)), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onNode(hasText("₱0.00") and hasText("Everything is paid")).assertIsDisplayed()
    }

    @Test
    fun `screen readers hear a row's full due date`() {
        val invoice = row(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15), isPaid = false)
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(listOf(invoice)), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        scrollTo(hasText("Sample Studio"))
        compose.onNode(hasText("Sample Studio") and hasContentDescription("Due Jan 15, 2027")).assertExists()
    }

    @Test
    fun `an unpaid invoice past its due date reads Overdue, in its row and in the summary`() {
        val due = LocalDate.of(2027, 1, 15)
        val invoices = listOf(
            row(1, "INV-001", "Sample Studio", 10_000, due, isPaid = false),
            row(2, "INV-002", "Example Bakery", 10_000, due, isPaid = true),
            row(3, "INV-003", "Demo Hardware", 10_000, due.plusDays(1), isPaid = false),
        )
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(content(invoices, today = due.plusDays(1)), onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
            }
        }

        compose.onNode(hasText("₱100.00") and hasText("1 invoice, part of outstanding")).assertIsDisplayed()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Sample Studio") and hasText("Overdue"))
        list.performScrollToNode(hasText("Example Bakery") and hasText("Paid"))
        list.performScrollToNode(hasText("Demo Hardware") and hasText("Unpaid")) // due today
    }

    @Test
    fun `filter chips show counts, and a newly chosen filter starts at the top`() {
        val invoices = (1L..40L).map {
            row(it, "INV-$it", "Client $it", 10_000, LocalDate.of(2027, 1, 1).plusDays(it), isPaid = it % 4 == 0L)
        }
        var state by mutableStateOf(content(invoices, filter = InvoiceFilter.Paid))
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    state = state,
                    onEvent = { if (it is InvoiceListEvent.FilterSelected) state = state.copy(controls = state.controls.copy(filter = it.filter)) },
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }
        compose.onNodeWithText("Paid (10)").assertIsSelected()
        // The totals cover every invoice, so they stay whatever the filter.
        compose.onNode(hasText("Outstanding") and hasText("₱3,000.00")).assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(5)

        compose.onNodeWithText("All (40)").performClick()

        compose.onNodeWithText("All (40)").assertIsSelected()
        compose.onNode(hasText("Outstanding") and hasText("₱3,000.00")).assertIsDisplayed()
        compose.onNodeWithText("Unpaid (30)").assertIsNotSelected()
    }

    @Test
    fun `a filter with no matches explains itself and keeps the chips`() {
        val unpaid = row(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15), isPaid = false)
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

        scrollTo(hasText("No paid invoices"))
        compose.onNodeWithText("No paid invoices").assertIsDisplayed()
        compose.onNodeWithText("All (1)").assertIsDisplayed()
    }

    @Test
    fun `totals show overdue as part of outstanding and this month's collections, whatever the filter`() {
        val due = LocalDate.of(2027, 1, 15)
        val invoices = listOf(
            row(1, "INV-001", "Sample Studio", 100_000, due), // overdue
            row(2, "INV-002", "Example Bakery", 50_000, due.plusDays(30)), // unpaid, not due yet
            row(3, "INV-003", "Demo Hardware", 25_000, due, isPaid = true, collectedInMonth = 25_000),
        )
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    content(invoices, today = due.plusDays(1), filter = InvoiceFilter.Paid),
                    onEvent = {},
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }

        compose.onNode(hasText("Outstanding") and hasText("₱1,500.00") and hasText("2 unpaid invoices")).assertIsDisplayed()
        compose.onNode(hasText("Overdue") and hasText("₱1,000.00") and hasText("1 invoice, part of outstanding"))
            .assertIsDisplayed()
        scrollTo(hasText("Collected this month"))
        compose.onNode(hasText("Collected this month") and hasText("₱250.00") and hasText("January 2027"))
            .assertIsDisplayed()
    }

    @Test
    fun `a search with no matches comes first, says so, and offers to clear it`() {
        val events = mutableListOf<InvoiceListEvent>()
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    content(listOf(row(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15))), query = "bakery"),
                    onEvent = { events += it },
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }

        compose.onNodeWithText("No invoices match “bakery”").assertIsDisplayed()
        compose.onNodeWithText("Outstanding").assertDoesNotExist() // totals return once the search is cleared
        compose.onNodeWithText("All (0)").assertIsDisplayed()
        compose.onNode(hasText("Clear search") and hasClickAction()).performClick()

        assertEquals(listOf<InvoiceListEvent>(InvoiceListEvent.QueryChanged("")), events)
    }

    @Test
    fun `typing in search sends the query`() {
        val events = mutableListOf<InvoiceListEvent>()
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    content(listOf(row(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15)))),
                    onEvent = { events += it },
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }

        compose.onNode(hasText("Search invoices") and hasSetTextAction()).performTextInput("studio")

        assertEquals(listOf<InvoiceListEvent>(InvoiceListEvent.QueryChanged("studio")), events)
    }

    @Test
    fun `the overdue filter explains when nothing is overdue`() {
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    content(listOf(row(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15))), filter = InvoiceFilter.Overdue),
                    onEvent = {},
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }

        scrollTo(hasText("No overdue invoices"))
        compose.onNodeWithText("No overdue invoices").assertIsDisplayed()
        compose.onNodeWithText("Overdue (0)").assertIsSelected()
    }

    @Test
    fun `month headings appear only in due-date order, and the sort menu marks the current order`() {
        val invoices = listOf(
            row(1, "INV-001", "Sample Studio", 10_000, LocalDate.of(2027, 1, 15)),
            row(2, "INV-002", "Example Bakery", 90_000, LocalDate.of(2027, 2, 1)),
        )
        var state by mutableStateOf(content(invoices))
        compose.setContent {
            InvoiceTrackerTheme {
                InvoiceListScreen(
                    state = state,
                    onEvent = { if (it is InvoiceListEvent.SortSelected) state = state.copy(controls = state.controls.copy(sort = it.sort)) },
                    onNewInvoice = {},
                    onInvoiceClick = {},
                )
            }
        }
        scrollTo(hasText("Due January 2027"))
        compose.onNodeWithText("Due January 2027").assertExists()

        compose.onNodeWithContentDescription("Sort").performClick()
        compose.onNodeWithText("Due date, oldest first").assertIsSelected()
        compose.onNodeWithText("Amount due, highest first").performClick()

        scrollTo(hasText("Sample Studio")) // the last row in this order
        compose.onNodeWithText("Due January 2027").assertDoesNotExist()
        compose.onNodeWithText("Due February 2027").assertDoesNotExist()
        compose.onNodeWithContentDescription("Sort").performClick()
        compose.onNodeWithText("Amount due, highest first").assertIsSelected()
    }

    /** Lazy rows below the fold aren't composed until scrolled to. */
    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
    }

    private fun content(
        invoices: List<InvoiceSummary>,
        today: LocalDate = LocalDate.of(2027, 1, 1),
        filter: InvoiceFilter = InvoiceFilter.All,
        query: String = "",
        sort: InvoiceSort = InvoiceSort.DueDate,
    ) = InvoiceListUiState.Content(invoices, today, ListControls(filter, query, sort))

    private fun row(
        id: Long,
        number: String,
        client: String,
        amount: Long,
        due: LocalDate,
        isPaid: Boolean = false,
        collectedInMonth: Long = 0,
    ) = InvoiceSummary(id, number, client, amount, due, paidCentavos = if (isPaid) amount else 0, collectedInMonthCentavos = collectedInMonth)
}
