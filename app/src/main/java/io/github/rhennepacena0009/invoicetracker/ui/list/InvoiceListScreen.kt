package io.github.rhennepacena0009.invoicetracker.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.model.statusOn
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataResult
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.PaymentStatusLabel
import io.github.rhennepacena0009.invoicetracker.ui.common.StatusMessage
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDay
import io.github.rhennepacena0009.invoicetracker.ui.format.formatMonth
import io.github.rhennepacena0009.invoicetracker.ui.format.formatPesos
import io.github.rhennepacena0009.invoicetracker.ui.format.formatWeekday
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import io.github.rhennepacena0009.invoicetracker.ui.theme.appColors
import io.github.rhennepacena0009.invoicetracker.ui.theme.tabularFigures
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun InvoiceListRoute(
    onNewInvoice: () -> Unit,
    onInvoiceClick: (Long) -> Unit,
    selectedInvoiceId: Long? = null,
    listState: LazyListState = rememberLazyListState(),
    viewModel: InvoiceListViewModel = viewModel(factory = InvoiceListViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sampleData by viewModel.sampleData.collectAsStateWithLifecycle()
    InvoiceListScreen(
        state = state,
        sampleData = sampleData,
        onEvent = viewModel::onEvent,
        onNewInvoice = {
            viewModel.onEvent(InvoiceListEvent.NewInvoiceClicked)
            onNewInvoice()
        },
        onInvoiceClick = onInvoiceClick,
        selectedInvoiceId = selectedInvoiceId,
        listState = listState,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceListScreen(
    state: InvoiceListUiState,
    onEvent: (InvoiceListEvent) -> Unit,
    onNewInvoice: () -> Unit,
    onInvoiceClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    sampleData: SampleDataStatus = SampleDataStatus.Unavailable,
    selectedInvoiceId: Long? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SampleDataMessages(sampleData, snackbarHostState, onShown = { onEvent(InvoiceListEvent.SampleDataMessageShown) })

    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.invoice_list_title), style = MaterialTheme.typography.headlineMedium) },
                    actions = {
                        if (sampleData != SampleDataStatus.Unavailable) {
                            SampleDataMenu(
                                enabled = sampleData != SampleDataStatus.Adding,
                                onAdd = { onEvent(InvoiceListEvent.AddSampleDataClicked) },
                            )
                        }
                    },
                )
                if (sampleData == SampleDataStatus.Adding) {
                    val adding = stringResource(R.string.sample_data_adding)
                    LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = adding })
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            NewInvoiceButton(listState, onNewInvoice)
        },
    ) { innerPadding ->
        CenteredContent(Modifier.padding(innerPadding)) {
            when (state) {
                InvoiceListUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                InvoiceListUiState.Empty -> StatusMessage(
                    title = stringResource(R.string.invoice_list_empty),
                    body = stringResource(R.string.invoice_list_empty_hint),
                    icon = R.drawable.ic_receipt,
                    modifier = Modifier.align(Alignment.Center),
                )
                InvoiceListUiState.Error -> StatusMessage(
                    title = stringResource(R.string.invoice_list_error),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { onEvent(InvoiceListEvent.RetryClicked) },
                    modifier = Modifier.align(Alignment.Center),
                )
                is InvoiceListUiState.Content -> FilteredInvoices(
                    state = state,
                    selectedInvoiceId = selectedInvoiceId,
                    listState = listState,
                    onFilterSelected = { onEvent(InvoiceListEvent.FilterSelected(it)) },
                    onInvoiceClick = onInvoiceClick,
                )
            }
        }
    }
}

/** Shrinks to its icon once the list is scrolled, so it covers less of the rows. */
@Composable
private fun NewInvoiceButton(listState: LazyListState, onClick: () -> Unit) {
    val expanded by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val label = stringResource(R.string.action_new_invoice)
    ExtendedFloatingActionButton(
        onClick = onClick,
        expanded = expanded,
        // The icon only needs its own label while the text is hidden.
        icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = label.takeUnless { expanded }) },
        text = { Text(label) },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    )
}

/** Debug and benchmark builds only: an overflow menu with the sample data action. */
@Composable
private fun SampleDataMenu(enabled: Boolean, onAdd: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more_options))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_add_sample_data)) },
            enabled = enabled,
            onClick = {
                expanded = false
                onAdd()
            },
        )
    }
}

@Composable
private fun SampleDataMessages(status: SampleDataStatus, hostState: SnackbarHostState, onShown: () -> Unit) {
    val resources = LocalResources.current
    val message = when (status) {
        is SampleDataStatus.Finished -> when (val result = status.result) {
            is SampleDataResult.Added ->
                resources.getQuantityString(R.plurals.sample_data_added, result.count, result.count)
            SampleDataResult.AlreadyAdded -> resources.getString(R.string.sample_data_already_added)
        }
        SampleDataStatus.Failed -> resources.getString(R.string.sample_data_failed)
        else -> null
    }
    LaunchedEffect(message) {
        if (message != null) {
            hostState.showSnackbar(message)
            onShown()
        }
    }
}

/** The filter stays put above the list, so it is in reach however far the list is scrolled. */
@Composable
private fun FilteredInvoices(
    state: InvoiceListUiState.Content,
    selectedInvoiceId: Long?,
    listState: LazyListState,
    onFilterSelected: (InvoiceFilter) -> Unit,
    onInvoiceClick: (Long) -> Unit,
) {
    // A newly chosen filter starts at the top; returning from an invoice keeps the position.
    var shownFilter by remember { mutableStateOf(state.filter) }
    SideEffect {
        if (shownFilter != state.filter) {
            listState.requestScrollToItem(0)
            shownFilter = state.filter
        }
    }

    Column(Modifier.fillMaxSize()) {
        FilterBar(state, onFilterSelected)
        if (state.visibleInvoices.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StatusMessage(
                    title = stringResource(
                        if (state.filter == InvoiceFilter.Paid) R.string.filter_no_paid else R.string.filter_no_unpaid,
                    ),
                    icon = R.drawable.ic_receipt,
                )
            }
        } else {
            InvoiceList(state, selectedInvoiceId, listState, onInvoiceClick)
        }
    }
}

@Composable
private fun FilterBar(state: InvoiceListUiState.Content, onFilterSelected: (InvoiceFilter) -> Unit) {
    // Wraps onto a second line when large text needs the room.
    FlowRow(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InvoiceFilter.entries.forEach { filter ->
            val selected = filter == state.filter
            val name = stringResource(
                when (filter) {
                    InvoiceFilter.All -> R.string.filter_all
                    InvoiceFilter.Unpaid -> R.string.status_unpaid
                    InvoiceFilter.Paid -> R.string.status_paid
                },
            )
            val count = when (filter) {
                InvoiceFilter.All -> state.invoices.size
                InvoiceFilter.Unpaid -> state.unpaidCount
                InvoiceFilter.Paid -> state.invoices.size - state.unpaidCount
            }
            FilterChip(
                selected = selected,
                onClick = { onFilterSelected(filter) },
                label = { Text(stringResource(R.string.filter_with_count, name, count)) },
                leadingIcon = if (selected) {
                    { Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun InvoiceList(
    state: InvoiceListUiState.Content,
    selectedInvoiceId: Long?,
    listState: LazyListState,
    onInvoiceClick: (Long) -> Unit,
) {
    // Room already sorts by due date, so grouping keeps that order.
    val months = remember(state) { state.visibleInvoices.groupBy { YearMonth.from(it.dueDate) }.toList() }

    // Bottom padding keeps the last row clear of the floating action button.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        // What is owed has no place above a list of paid invoices.
        if (state.filter != InvoiceFilter.Paid) {
            item(key = "summary", contentType = "summary") { UnpaidSummary(state) }
        }
        months.forEach { (month, monthInvoices) ->
            stickyHeader(key = month.toString(), contentType = "month") { MonthHeader(month) }
            itemsIndexed(monthInvoices, key = { _, it -> it.id }, contentType = { _, _ -> "invoice" }) { index, invoice ->
                InvoiceRow(
                    invoice = invoice,
                    status = invoice.statusOn(state.today),
                    shapes = ListItemDefaults.segmentedShapes(index, monthInvoices.size),
                    selected = invoice.id == selectedInvoiceId,
                    onClick = { onInvoiceClick(invoice.id) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** What is still owed, across every invoice. It scrolls away with the list. */
@Composable
private fun UnpaidSummary(state: InvoiceListUiState.Content) {
    val colors = MaterialTheme.appColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.summaryContainer,
        contentColor = colors.onSummaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(20.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.summary_total_unpaid), style = MaterialTheme.typography.titleSmall)
            Text(
                text = formatPesos(state.unpaidCentavos),
                style = MaterialTheme.typography.displaySmall.tabularFigures,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 12.sp,
                    maxFontSize = MaterialTheme.typography.displaySmall.fontSize,
                ),
            )
            Text(
                text = summaryText(state),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun summaryText(state: InvoiceListUiState.Content): String {
    if (state.unpaidCount == 0) return stringResource(R.string.summary_all_paid)
    val total = state.invoices.size
    val unpaid = pluralStringResource(R.plurals.summary_unpaid_count, total, state.unpaidCount, total)
    if (state.overdueCount == 0) return unpaid
    val overdue = pluralStringResource(R.plurals.summary_overdue_count, state.overdueCount, state.overdueCount)
    return stringResource(R.string.summary_with_overdue, unpaid, overdue)
}

/** Stays at the top while its month scrolls by, so it needs an opaque background. */
@Composable
private fun MonthHeader(month: YearMonth) {
    Text(
        text = stringResource(R.string.invoice_due_on, formatMonth(month)),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 4.dp, top = 16.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun InvoiceRow(
    invoice: InvoiceSummary,
    status: PaymentStatus,
    shapes: ListItemShapes,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = shapes,
        modifier = modifier,
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            trailingContentColor = MaterialTheme.colorScheme.onSurface,
            selectedTrailingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { DueDay(invoice.dueDate) },
        supportingContent = { Text(invoice.invoiceNumber) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(formatPesos(invoice.amountCentavos), style = MaterialTheme.typography.titleMedium.tabularFigures)
                PaymentStatusLabel(status)
            }
        },
    ) {
        Text(invoice.clientName, style = MaterialTheme.typography.titleMedium)
    }
}

/** The day within the month above it. Screen readers get the full date instead of "15, Fri". */
@Composable
private fun DueDay(dueDate: LocalDate) {
    val fullDate = stringResource(R.string.invoice_due_on, formatDate(dueDate))
    // 2.5 times the weekday's text size, so names still line up from row to row in large text.
    val width = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.fontSize.toDp() * 2.5f }
    Column(
        modifier = Modifier.widthIn(min = width).clearAndSetSemantics { contentDescription = fullDate },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = formatDay(dueDate),
            style = MaterialTheme.typography.titleLarge.tabularFigures,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = formatWeekday(dueDate),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun InvoiceListContentPreview() {
    InvoiceTrackerTheme(dynamicColor = false) {
        InvoiceListScreen(
            state = InvoiceListUiState.Content(
                listOf(
                    InvoiceSummary(1, "INV-001", "Sample Studio", 275_000, LocalDate.of(2027, 1, 15), isPaid = true),
                    InvoiceSummary(2, "INV-002", "Example Bakery", 99_950, LocalDate.of(2027, 2, 1), isPaid = false),
                    InvoiceSummary(3, "INV-003", "Demo Hardware", 120_000, LocalDate.of(2027, 2, 9), isPaid = false),
                ),
                today = LocalDate.of(2027, 2, 5),
            ),
            onEvent = {},
            onNewInvoice = {},
            onInvoiceClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun InvoiceListEmptyPreview() {
    InvoiceTrackerTheme(dynamicColor = false) {
        InvoiceListScreen(InvoiceListUiState.Empty, onEvent = {}, onNewInvoice = {}, onInvoiceClick = {})
    }
}
