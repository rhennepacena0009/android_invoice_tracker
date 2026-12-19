package io.github.rhennepacena0009.invoicetracker.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.ui.common.BackTopAppBar
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.PaymentStatusLabel
import io.github.rhennepacena0009.invoicetracker.ui.common.StatusMessage
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.formatPesos
import io.github.rhennepacena0009.invoicetracker.ui.format.paidOnDate
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import java.time.Instant
import java.time.LocalDate

@Composable
fun InvoiceDetailRoute(
    invoiceId: Long,
    onEdit: () -> Unit,
    onBack: (() -> Unit)?,
    viewModel: InvoiceDetailViewModel = viewModel(factory = InvoiceDetailViewModel.factory(invoiceId)),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    InvoiceDetailScreen(state = state, onEvent = viewModel::onEvent, onEdit = onEdit, onBack = onBack)
}

@Composable
fun InvoiceDetailScreen(
    state: InvoiceDetailUiState,
    onEvent: (InvoiceDetailEvent) -> Unit,
    onEdit: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val content = state.content
    Scaffold(
        modifier = modifier,
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.detail_title),
                onBack = onBack,
                actions = {
                    if (content is DetailContent.Loaded) {
                        IconButton(onClick = onEdit, enabled = !state.isMarkingPaid) {
                            Icon(
                                painterResource(R.drawable.ic_edit),
                                contentDescription = stringResource(R.string.action_edit_invoice),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        CenteredContent(Modifier.padding(innerPadding)) {
            when (content) {
                DetailContent.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                DetailContent.NotFound -> StatusMessage(
                    title = stringResource(R.string.invoice_not_found),
                    actionLabel = if (onBack != null) stringResource(R.string.action_back_to_invoices) else null,
                    onAction = { onBack?.invoke() },
                    modifier = Modifier.align(Alignment.Center),
                )
                DetailContent.Failed -> StatusMessage(
                    title = stringResource(R.string.invoice_load_error),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { onEvent(InvoiceDetailEvent.RetryLoadClicked) },
                    modifier = Modifier.align(Alignment.Center),
                )
                is DetailContent.Loaded -> InvoiceDetails(content.invoice, state, onEvent)
            }
        }
    }

    if (state.showMarkPaidDialog && content is DetailContent.Loaded) {
        AlertDialog(
            onDismissRequest = { onEvent(InvoiceDetailEvent.MarkPaidDismissed) },
            title = { Text(stringResource(R.string.mark_paid_title, content.invoice.invoiceNumber)) },
            text = { Text(stringResource(R.string.mark_paid_message)) },
            confirmButton = {
                TextButton(onClick = { onEvent(InvoiceDetailEvent.MarkPaidConfirmed) }) {
                    Text(stringResource(R.string.action_mark_paid))
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(InvoiceDetailEvent.MarkPaidDismissed) }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun InvoiceDetails(
    invoice: Invoice,
    state: InvoiceDetailUiState,
    onEvent: (InvoiceDetailEvent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = invoice.invoiceNumber,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )

        DetailField(label = stringResource(R.string.detail_status)) {
            PaymentStatusLabel(isPaid = invoice.isPaid)
        }
        HorizontalDivider()
        DetailField(stringResource(R.string.detail_client), invoice.clientName)
        DetailField(stringResource(R.string.detail_amount), formatPesos(invoice.amountCentavos))
        DetailField(stringResource(R.string.detail_due_date), formatDate(invoice.dueDate))
        invoice.paidAt?.let { paidAt ->
            DetailField(stringResource(R.string.detail_paid_on), formatDate(paidOnDate(paidAt)))
        }

        if (!invoice.isPaid) {
            if (state.markPaidFailed) {
                Text(
                    text = stringResource(R.string.mark_paid_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Button(
                onClick = { onEvent(InvoiceDetailEvent.MarkPaidClicked) },
                enabled = !state.isMarkingPaid,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isMarkingPaid) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.action_marking_paid), Modifier.padding(start = 8.dp))
                } else {
                    Text(stringResource(R.string.action_mark_paid))
                }
            }
        }
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    DetailField(label) { Text(value, style = MaterialTheme.typography.bodyLarge) }
}

/** A label above its value, read together by screen readers. */
@Composable
private fun DetailField(label: String, value: @Composable () -> Unit) {
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row { value() }
    }
}

private val previewInvoice = Invoice(
    id = 1,
    invoiceNumber = "INV-2027-001",
    clientName = "Sample Design Studio",
    amountCentavos = 250_050,
    dueDate = LocalDate.of(2027, 1, 15),
    paidAt = null,
)

@Preview(name = "Unpaid", widthDp = 360)
@Composable
private fun UnpaidPreview() {
    InvoiceTrackerTheme(dynamicColor = false) {
        InvoiceDetailScreen(InvoiceDetailUiState(DetailContent.Loaded(previewInvoice)), {}, {}, {})
    }
}

@Preview(name = "Paid, tablet", widthDp = 840, heightDp = 600)
@Composable
private fun PaidPreview() {
    InvoiceTrackerTheme(dynamicColor = false) {
        val paid = previewInvoice.copy(paidAt = Instant.parse("2027-01-10T02:00:00Z"))
        InvoiceDetailScreen(InvoiceDetailUiState(DetailContent.Loaded(paid)), {}, {}, {})
    }
}
