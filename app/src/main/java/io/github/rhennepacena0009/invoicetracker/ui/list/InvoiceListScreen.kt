package io.github.rhennepacena0009.invoicetracker.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataResult
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.PaymentStatusLabel
import io.github.rhennepacena0009.invoicetracker.ui.common.StatusMessage
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.formatPesos
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import java.time.LocalDate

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
        onNewInvoice = onNewInvoice,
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
                    title = { Text(stringResource(R.string.invoice_list_title)) },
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
            ExtendedFloatingActionButton(
                onClick = onNewInvoice,
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(stringResource(R.string.action_new_invoice)) },
            )
        },
    ) { innerPadding ->
        CenteredContent(Modifier.padding(innerPadding)) {
            when (state) {
                InvoiceListUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                InvoiceListUiState.Empty -> StatusMessage(
                    title = stringResource(R.string.invoice_list_empty),
                    body = stringResource(R.string.invoice_list_empty_hint),
                    modifier = Modifier.align(Alignment.Center),
                )
                InvoiceListUiState.Error -> StatusMessage(
                    title = stringResource(R.string.invoice_list_error),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { onEvent(InvoiceListEvent.RetryClicked) },
                    modifier = Modifier.align(Alignment.Center),
                )
                is InvoiceListUiState.Content -> InvoiceList(state.invoices, selectedInvoiceId, listState, onInvoiceClick)
            }
        }
    }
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

@Composable
private fun InvoiceList(
    invoices: List<InvoiceSummary>,
    selectedInvoiceId: Long?,
    listState: LazyListState,
    onInvoiceClick: (Long) -> Unit,
) {
    // Bottom padding keeps the last row clear of the floating action button.
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
        items(invoices, key = { it.id }, contentType = { "invoice" }) { invoice ->
            InvoiceRow(invoice, selected = invoice.id == selectedInvoiceId, onClick = { onInvoiceClick(invoice.id) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun InvoiceRow(invoice: InvoiceSummary, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        selected = selected,
        onClick = onClick,
        overlineContent = { Text(invoice.invoiceNumber) },
        supportingContent = { Text(stringResource(R.string.invoice_due_on, formatDate(invoice.dueDate))) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(formatPesos(invoice.amountCentavos), style = MaterialTheme.typography.titleMedium)
                PaymentStatusLabel(invoice.isPaid)
            }
        },
    ) {
        Text(invoice.clientName)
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
                ),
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
