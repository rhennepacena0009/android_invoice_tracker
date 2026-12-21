package io.github.rhennepacena0009.invoicetracker.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.CollectionTotals
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.model.statusOn
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataResult
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.PaymentStatusLabel
import io.github.rhennepacena0009.invoicetracker.ui.common.isNarrowerForTextThan
import io.github.rhennepacena0009.invoicetracker.ui.common.StatusMessage
import io.github.rhennepacena0009.invoicetracker.ui.common.newInvoiceButtonContainer
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDay
import io.github.rhennepacena0009.invoicetracker.ui.format.formatMonth
import io.github.rhennepacena0009.invoicetracker.ui.format.formatPesos
import io.github.rhennepacena0009.invoicetracker.ui.format.formatWeekday
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import io.github.rhennepacena0009.invoicetracker.ui.theme.appColors
import io.github.rhennepacena0009.invoicetracker.ui.theme.tabularFigures
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun InvoiceListRoute(
    onNewInvoice: () -> Unit,
    onInvoiceClick: (Long) -> Unit,
    onOpenBackup: () -> Unit,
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
        onOpenBackup = onOpenBackup,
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
    onOpenBackup: () -> Unit = {},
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
                        if (state is InvoiceListUiState.Content) {
                            SortMenu(state.sort, onSelected = { onEvent(InvoiceListEvent.SortSelected(it)) })
                        }
                        OverflowMenu(
                            onOpenBackup = onOpenBackup,
                            sampleData = sampleData,
                            onAddSampleData = { onEvent(InvoiceListEvent.AddSampleDataClicked) },
                        )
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
                is InvoiceListUiState.Content -> ListContent(
                    state = state,
                    selectedInvoiceId = selectedInvoiceId,
                    listState = listState,
                    onEvent = onEvent,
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
        icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
        text = { Text(label) },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        // Grows into the New invoice form when tapped. Material hides its own text from screen
        // readers, so the button carries the name itself, expanded or not.
        modifier = Modifier.newInvoiceButtonContainer().semantics { contentDescription = label },
    )
}

@Composable
private fun SortMenu(selected: InvoiceSort, onSelected: (InvoiceSort) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.action_sort))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        InvoiceSort.entries.forEach { sort ->
            val isSelected = sort == selected
            DropdownMenuItem(
                text = { Text(stringResource(sort.label)) },
                // The check is drawn for everyone; screen readers hear "selected" from the semantics.
                trailingIcon = if (isSelected) {
                    { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                } else {
                    null
                },
                modifier = Modifier.semantics { this.selected = isSelected },
                onClick = {
                    expanded = false
                    onSelected(sort)
                },
            )
        }
    }
}

private val InvoiceSort.label: Int
    get() = when (this) {
        InvoiceSort.DueDate -> R.string.sort_due_date
        InvoiceSort.AmountDue -> R.string.sort_amount_due
        InvoiceSort.ClientName -> R.string.sort_client_name
        InvoiceSort.RecentlyAdded -> R.string.sort_recently_added
    }

/** Backup and restore; in debug and benchmark builds, also the sample data action. */
@Composable
private fun OverflowMenu(onOpenBackup: () -> Unit, sampleData: SampleDataStatus, onAddSampleData: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more_options))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_backup_restore)) },
            onClick = {
                expanded = false
                onOpenBackup()
            },
        )
        if (sampleData != SampleDataStatus.Unavailable) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_add_sample_data)) },
                enabled = sampleData != SampleDataStatus.Adding,
                onClick = {
                    expanded = false
                    onAddSampleData()
                },
            )
        }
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

/** Search and filters stay put above the list, so they are in reach however far it is scrolled. */
@Composable
private fun ListContent(
    state: InvoiceListUiState.Content,
    selectedInvoiceId: Long?,
    listState: LazyListState,
    onEvent: (InvoiceListEvent) -> Unit,
    onInvoiceClick: (Long) -> Unit,
) {
    // A new filter, sort or search starts at the top; returning from an invoice keeps the position.
    var shownControls by remember { mutableStateOf(state.controls) }
    SideEffect {
        if (shownControls != state.controls) {
            listState.requestScrollToItem(0)
            shownControls = state.controls
        }
    }

    Column(Modifier.fillMaxSize()) {
        SearchField(state.query, onQueryChange = { onEvent(InvoiceListEvent.QueryChanged(it)) })
        FilterBar(state, onFilterSelected = { onEvent(InvoiceListEvent.FilterSelected(it)) })
        InvoiceList(
            state = state,
            selectedInvoiceId = selectedInvoiceId,
            listState = listState,
            onClearSearch = { onEvent(InvoiceListEvent.QueryChanged("")) },
            onInvoiceClick = onInvoiceClick,
        )
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        label = { Text(stringResource(R.string.search_label)) },
        placeholder = { Text(stringResource(R.string.search_placeholder)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.action_clear_search))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
    )
}

@Composable
private fun FilterBar(state: InvoiceListUiState.Content, onFilterSelected: (InvoiceFilter) -> Unit) {
    // One line that scrolls sideways, so large text doesn't push the list down.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InvoiceFilter.entries.forEach { filter ->
            val selected = filter == state.filter
            val name = stringResource(
                when (filter) {
                    InvoiceFilter.All -> R.string.filter_all
                    InvoiceFilter.Unpaid -> R.string.status_unpaid
                    InvoiceFilter.Overdue -> R.string.status_overdue
                    InvoiceFilter.Paid -> R.string.status_paid
                },
            )
            FilterChip(
                selected = selected,
                onClick = { onFilterSelected(filter) },
                label = { Text(stringResource(R.string.filter_with_count, name, state.filterCounts.getValue(filter))) },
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
    onClearSearch: () -> Unit,
    onInvoiceClick: (Long) -> Unit,
) {
    // Month headings only make sense when the list is in due-date order.
    val groups = remember(state) {
        if (state.sort == InvoiceSort.DueDate) {
            state.visibleInvoices.groupBy { YearMonth.from(it.dueDate) }.toList()
        } else {
            listOf(null to state.visibleInvoices)
        }
    }

    // Bottom padding keeps the last row clear of the floating action button.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        // While searching, results come first: the keyboard already covers half the screen. The totals
        // don't depend on the search, so they return unchanged once it is cleared.
        if (state.query.isBlank()) {
            item(key = "summary", contentType = "summary") { CollectionSummary(state.totals, YearMonth.from(state.today)) }
        }
        if (state.visibleInvoices.isEmpty()) {
            item(key = "no-matches", contentType = "message") { NoMatches(state, onClearSearch) }
        }
        groups.forEach { (month, invoices) ->
            if (month != null) {
                stickyHeader(key = month.toString(), contentType = "month") { MonthHeader(month) }
            }
            itemsIndexed(invoices, key = { _, it -> it.id }, contentType = { _, _ -> "invoice" }) { index, invoice ->
                InvoiceRow(
                    invoice = invoice,
                    status = invoice.statusOn(state.today),
                    shapes = ListItemDefaults.segmentedShapes(index, invoices.size),
                    selected = invoice.id == selectedInvoiceId,
                    onClick = { onInvoiceClick(invoice.id) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun NoMatches(state: InvoiceListUiState.Content, onClearSearch: () -> Unit) {
    val query = state.query.trim()
    Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
        if (query.isNotEmpty()) {
            StatusMessage(
                title = stringResource(R.string.search_no_results, query),
                body = stringResource(R.string.search_no_results_hint),
                actionLabel = stringResource(R.string.action_clear_search),
                onAction = onClearSearch,
            )
        } else {
            StatusMessage(
                title = stringResource(
                    when (state.filter) {
                        InvoiceFilter.Paid -> R.string.filter_no_paid
                        InvoiceFilter.Overdue -> R.string.filter_no_overdue
                        else -> R.string.filter_no_unpaid
                    },
                ),
            )
        }
    }
}

/**
 * Outstanding money leads; overdue (a part of it) and this month's collections support it. The
 * totals cover every invoice, whatever the filter or search, and scroll away with the list.
 */
@Composable
private fun CollectionSummary(totals: CollectionTotals, month: YearMonth) {
    val colors = MaterialTheme.appColors
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = colors.summaryContainer,
        contentColor = colors.onSummaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(stringResource(R.string.summary_outstanding), style = MaterialTheme.typography.titleSmall)
                Amount(totals.outstandingCentavos, MaterialTheme.typography.displaySmall)
                Text(
                    text = if (totals.outstandingCount == 0) {
                        stringResource(R.string.summary_all_paid)
                    } else {
                        pluralStringResource(R.plurals.summary_outstanding_count, totals.outstandingCount, totals.outstandingCount)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            // Side by side when there is room; stacked on narrow screens or with large text.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 2,
            ) {
                SummaryFigure(
                    label = { PaymentStatusLabel(PaymentStatus.Overdue) },
                    amount = totals.overdueCentavos,
                    detail = if (totals.overdueCount == 0) {
                        stringResource(R.string.summary_none_overdue)
                    } else {
                        pluralStringResource(R.plurals.summary_overdue_count, totals.overdueCount, totals.overdueCount)
                    },
                    modifier = Modifier.weight(1f).widthIn(min = 112.dp),
                )
                SummaryFigure(
                    label = { Text(stringResource(R.string.summary_collected), style = MaterialTheme.typography.titleSmall) },
                    amount = totals.collectedThisMonthCentavos,
                    detail = formatMonth(month),
                    modifier = Modifier.weight(1f).widthIn(min = 112.dp),
                )
            }
        }
    }
}

@Composable
private fun SummaryFigure(
    label: @Composable () -> Unit,
    amount: BigInteger,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        label()
        Amount(amount, MaterialTheme.typography.titleLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall)
    }
}

/** Shrinks to stay on one line: a long amount broken across lines is easy to misread. */
@Composable
private fun Amount(centavos: BigInteger, style: TextStyle) {
    Text(
        text = formatPesos(centavos),
        style = style.tabularFigures,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize),
    )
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
    BoxWithConstraints(modifier) {
        // Too little room for name and amount side by side: the amount moves under the name.
        val stacked = isNarrowerForTextThan(280.dp)
        val amount: @Composable () -> Unit = {
            // Owed leads; a paid invoice shows what it was for; a void one shows its amount struck through.
            Text(
                text = formatPesos(if (invoice.isPaid || invoice.isVoid) invoice.amountCentavos else invoice.balanceCentavos),
                style = MaterialTheme.typography.titleMedium.tabularFigures.let {
                    if (invoice.isVoid) it.copy(textDecoration = TextDecoration.LineThrough) else it
                },
                color = if (invoice.isVoid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
        SegmentedListItem(
            selected = selected,
            onClick = onClick,
            shapes = shapes,
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                trailingContentColor = MaterialTheme.colorScheme.onSurface,
                selectedTrailingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            verticalAlignment = Alignment.CenterVertically,
            leadingContent = { DueDay(invoice.dueDate) },
            supportingContent = {
                Column {
                    Text(invoice.invoiceNumber)
                    if (invoice.paidCentavos > 0 && !invoice.isPaid) {
                        Text(stringResource(R.string.row_paid_of_total, formatPesos(invoice.paidCentavos), formatPesos(invoice.amountCentavos)))
                    }
                    if (stacked) {
                        FlowRow(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            amount()
                            PaymentStatusLabel(status)
                        }
                    }
                }
            },
            // What is still owed leads; a paid invoice shows what it was for.
            trailingContent = if (stacked) null else {
                {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        amount()
                        PaymentStatusLabel(status)
                    }
                }
            },
        ) {
            Text(invoice.clientName, style = MaterialTheme.typography.titleMedium)
        }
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
                    InvoiceSummary(1, "INV-001", "Sample Studio", 275_000, LocalDate.of(2027, 1, 15), paidCentavos = 275_000),
                    InvoiceSummary(2, "INV-002", "Example Bakery", 99_950, LocalDate.of(2027, 2, 1)),
                    InvoiceSummary(3, "INV-003", "Demo Hardware", 120_000, LocalDate.of(2027, 2, 9)),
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
