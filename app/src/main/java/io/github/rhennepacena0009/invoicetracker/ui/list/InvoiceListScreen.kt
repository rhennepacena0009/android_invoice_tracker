package io.github.rhennepacena0009.invoicetracker.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.PaymentStatusLabel
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.formatPesos
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import java.time.LocalDate

@Composable
fun InvoiceListRoute(
    onNewInvoice: () -> Unit,
    onInvoiceClick: (Long) -> Unit,
    viewModel: InvoiceListViewModel = viewModel(factory = InvoiceListViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    InvoiceListScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onNewInvoice = onNewInvoice,
        onInvoiceClick = onInvoiceClick,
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
) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.invoice_list_title)) }) },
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
                InvoiceListUiState.Empty -> Message(
                    title = stringResource(R.string.invoice_list_empty),
                    body = stringResource(R.string.invoice_list_empty_hint),
                    modifier = Modifier.align(Alignment.Center),
                )
                InvoiceListUiState.Error -> Message(
                    title = stringResource(R.string.invoice_list_error),
                    body = null,
                    modifier = Modifier.align(Alignment.Center),
                    action = {
                        Button(onClick = { onEvent(InvoiceListEvent.RetryClicked) }) {
                            Text(stringResource(R.string.action_retry))
                        }
                    },
                )
                is InvoiceListUiState.Content -> InvoiceList(state.invoices, onInvoiceClick)
            }
        }
    }
}

@Composable
private fun InvoiceList(invoices: List<InvoiceSummary>, onInvoiceClick: (Long) -> Unit) {
    // Bottom padding keeps the last row clear of the floating action button.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        items(invoices, key = { it.id }, contentType = { "invoice" }) { invoice ->
            InvoiceRow(invoice, onClick = { onInvoiceClick(invoice.id) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun InvoiceRow(invoice: InvoiceSummary, onClick: () -> Unit) {
    ListItem(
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

@Composable
private fun Message(
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        action?.invoke()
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
