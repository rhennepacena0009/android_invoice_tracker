package io.github.rhennepacena0009.invoicetracker.ui.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.Payment
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.ui.common.BackTopAppBar
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.MaxSheetWidth
import io.github.rhennepacena0009.invoicetracker.ui.common.PaymentStatusLabel
import io.github.rhennepacena0009.invoicetracker.ui.common.isNarrowerForTextThan
import io.github.rhennepacena0009.invoicetracker.ui.common.ReceiptShape
import io.github.rhennepacena0009.invoicetracker.ui.common.StatusMessage
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.formatPesos
import io.github.rhennepacena0009.invoicetracker.ui.format.paidOnDate
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import io.github.rhennepacena0009.invoicetracker.ui.theme.tabularFigures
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
                    // An active payment or voiding locks the details, so Edit is offered only before.
                    if (content is DetailContent.Loaded && !content.invoice.isLocked) {
                        IconButton(onClick = onEdit, enabled = !state.isRecording) {
                            Icon(
                                painterResource(R.drawable.ic_edit),
                                contentDescription = stringResource(R.string.action_edit_invoice),
                            )
                        }
                    }
                    if (state.canOfferVoid) {
                        DetailMenu(enabled = !state.isRecording, onVoid = { onEvent(InvoiceDetailEvent.VoidClicked) })
                    }
                },
            )
        },
    ) { innerPadding ->
        CenteredContent(Modifier.padding(innerPadding), maxWidth = MaxSheetWidth) {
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
                is DetailContent.Loaded -> InvoiceDetails(content.invoice, content.status, state, onEvent)
            }
        }
    }

    if (content is DetailContent.Loaded) {
        when (val dialog = state.dialog) {
            is PaymentDialog.MarkPaid -> MarkPaidDialog(content.invoice, dialog, state, onEvent)
            is PaymentDialog.RecordPayment -> RecordPaymentDialog(content.invoice, dialog, state, onEvent)
            null -> Unit
        }
        state.reversal?.let { reversal ->
            content.invoice.payments.firstOrNull { it.id == reversal.paymentId }?.let { payment ->
                ReversePaymentDialog(payment, reversal, state.isUpdating, onEvent)
            }
        }
        state.voidDialog?.let { VoidInvoiceDialog(content.invoice, it, state.isUpdating, onEvent) }
    }
}

@Composable
private fun InvoiceDetails(
    invoice: Invoice,
    status: PaymentStatus,
    state: InvoiceDetailUiState,
    onEvent: (InvoiceDetailEvent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        InvoiceReceipt(invoice, status)
        when {
            invoice.isVoid -> LockedNote(stringResource(R.string.detail_void_note))
            invoice.isLocked -> LockedNote(stringResource(R.string.detail_locked_note))
        }
        // Slides away once Room reports the invoice paid, instead of vanishing.
        AnimatedVisibility(visible = invoice.canRecordPayment) {
            PaymentActions(
                isRecording = state.isRecording || !invoice.canRecordPayment,
                onMarkPaid = { onEvent(InvoiceDetailEvent.MarkPaidClicked) },
                onRecordPayment = { onEvent(InvoiceDetailEvent.RecordPaymentClicked) },
            )
        }
        PaymentHistory(
            payments = invoice.payments,
            canReverse = state.canReverse && !state.isRecording && !state.isUpdating,
            onReverse = { onEvent(InvoiceDetailEvent.ReversePaymentClicked(it)) },
        )
    }
}

/** The invoice as a paper receipt: the amount leads, everything else supports it. */
@Composable
private fun InvoiceReceipt(invoice: Invoice, status: PaymentStatus) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = ReceiptShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
      BoxWithConstraints {
        // In large text on a narrow screen, labels go above their values so amounts stay whole.
        val stacked = isNarrowerForTextThan(260.dp)
        Column(
            modifier = Modifier
                .animateContentSize()
                .padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 24.dp + ReceiptShape.ToothHeight),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Tall enough for the stamp, so the amount below doesn't move when it lands. When the
            // number and stamp don't fit side by side, the stamp wraps under the number.
            FlowRow(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = invoice.invoiceNumber,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 16.dp).semantics { heading() },
                )
                ReceiptStatus(status)
            }
            // Shrinks to stay on one line: a long amount broken across lines is easy to misread.
            Text(
                text = formatPesos(invoice.amountCentavos),
                style = MaterialTheme.typography.displaySmall.tabularFigures,
                // A void invoice's amount is struck through: it no longer counts.
                textDecoration = if (invoice.isVoid) TextDecoration.LineThrough else null,
                color = if (invoice.isVoid) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 12.sp,
                    maxFontSize = MaterialTheme.typography.displaySmall.fontSize,
                ),
            )
            TearLine()
            DetailRow(stringResource(R.string.detail_client), invoice.clientName, stacked = stacked)
            DetailRow(stringResource(R.string.detail_due_date), formatDate(invoice.dueDate), stacked = stacked)
            invoice.voided?.let { voided ->
                DetailRow(stringResource(R.string.detail_voided_on), formatDate(paidOnDate(voided.voidedAt)), stacked = stacked)
                DetailRow(stringResource(R.string.detail_void_reason), voided.reason, stacked = stacked)
            }
            if (invoice.paidCentavos > 0) {
                DetailRow(stringResource(R.string.detail_paid_so_far), formatPesos(invoice.paidCentavos), stacked = stacked)
            }
            val paidAt = invoice.paidAt
            when {
                paidAt != null ->
                    DetailRow(stringResource(R.string.detail_paid_on), formatDate(paidOnDate(paidAt)), stacked = stacked)
                invoice.paidCentavos > 0 -> DetailRow(
                    stringResource(R.string.detail_balance_due),
                    formatPesos(invoice.balanceCentavos),
                    emphasized = true,
                    stacked = stacked,
                )
            }
        }
      }
    }
}

/** Recording a payment stamps the receipt. A receipt that opens already paid doesn't animate. */
@Composable
private fun ReceiptStatus(status: PaymentStatus) {
    val isPaid = status == PaymentStatus.Paid
    val haptics = LocalHapticFeedback.current
    var shownAsPaid by remember { mutableStateOf(isPaid) }
    LaunchedEffect(isPaid) {
        if (isPaid && !shownAsPaid) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        shownAsPaid = isPaid
    }
    AnimatedContent(
        targetState = status,
        transitionSpec = {
            val stamp = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
            val enter = if (targetState == PaymentStatus.Paid) scaleIn(stamp, initialScale = 1.4f) + fadeIn() else fadeIn()
            enter togetherWith fadeOut() using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.CenterEnd,
        label = "receipt status",
    ) { shown ->
        if (shown == PaymentStatus.Paid) PaidStamp() else PaymentStatusLabel(shown)
    }
}

@Composable
private fun PaymentActions(isRecording: Boolean, onMarkPaid: () -> Unit, onRecordPayment: () -> Unit) {
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onMarkPaid,
            enabled = !isRecording,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            if (isRecording) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.action_recording_payment), Modifier.padding(start = 8.dp))
            } else {
                Text(stringResource(R.string.action_mark_paid), style = MaterialTheme.typography.titleMedium)
            }
        }
        OutlinedButton(
            onClick = onRecordPayment,
            enabled = !isRecording,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.action_record_payment))
        }
    }
}

/** Why the Edit action is gone. */
@Composable
private fun LockedNote(text: String) {
    Row(
        modifier = Modifier.padding(top = 16.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val iconSize = with(LocalDensity.current) { 18.sp.toDp() }
        Icon(painterResource(R.drawable.ic_lock), contentDescription = null, Modifier.size(iconSize), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Every recorded payment, oldest first. Payments are permanent, so this is the audit trail: a
 * reversed payment stays here, struck through, with when and why it was reversed.
 */
@Composable
private fun PaymentHistory(payments: List<Payment>, canReverse: Boolean, onReverse: (Long) -> Unit) {
    Column(Modifier.padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.payment_history_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (payments.isEmpty()) {
            Text(
                text = stringResource(R.string.payment_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            BoxWithConstraints {
                val stacked = isNarrowerForTextThan(260.dp)
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    payments.forEach { payment ->
                        PaymentEntry(payment, stacked, canReverse = canReverse && payment.isActive, onReverse = { onReverse(payment.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentEntry(payment: Payment, stacked: Boolean, canReverse: Boolean, onReverse: () -> Unit) {
    val date = formatDate(paidOnDate(payment.recordedAt))
    val amount = formatPesos(payment.amountCentavos)
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        DetailRow(date, amount, stacked = stacked, struck = !payment.isActive)
        val facts = listOfNotNull(payment.method?.let { paymentMethodLabel(it) }, payment.reference)
        if (facts.isNotEmpty()) {
            Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = secondary)
        }
        payment.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = secondary) }
        payment.reversal?.let { reversal ->
            Text(
                text = stringResource(R.string.payment_reversed_detail, formatDate(paidOnDate(reversal.reversedAt)), reversal.reason),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (canReverse) {
            val described = stringResource(R.string.action_reverse_payment_described, date, amount)
            TextButton(
                onClick = onReverse,
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp).semantics { contentDescription = described },
            ) {
                Text(stringResource(R.string.action_reverse_payment))
            }
        }
    }
}

@Composable
fun paymentMethodLabel(method: PaymentMethod): String = stringResource(
    when (method) {
        PaymentMethod.Cash -> R.string.payment_method_cash
        PaymentMethod.GCash -> R.string.payment_method_gcash
        PaymentMethod.Maya -> R.string.payment_method_maya
        PaymentMethod.BankTransfer -> R.string.payment_method_bank
        PaymentMethod.Cheque -> R.string.payment_method_cheque
        PaymentMethod.Other -> R.string.payment_method_other
    },
)

/** The invoice's other actions. Void is the only one, so it can't be tapped by accident from the bar. */
@Composable
private fun DetailMenu(enabled: Boolean, onVoid: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more_options))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_void_invoice)) },
            enabled = enabled,
            onClick = {
                expanded = false
                onVoid()
            },
        )
    }
}

@Composable
private fun MarkPaidDialog(
    invoice: Invoice,
    dialog: PaymentDialog.MarkPaid,
    state: InvoiceDetailUiState,
    onEvent: (InvoiceDetailEvent) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onEvent(InvoiceDetailEvent.PaymentDismissed) },
        title = { Text(stringResource(R.string.mark_paid_title, invoice.invoiceNumber)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.mark_paid_message, formatPesos(invoice.balanceCentavos)))
                // Above the optional fields, so it is seen without scrolling.
                if (state.paymentFailed) PaymentFailedText()
                PaymentDetailsFields(dialog.details, enabled = !state.isRecording, onEvent = onEvent)
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(InvoiceDetailEvent.PaymentConfirmed) }, enabled = !state.isRecording) {
                Text(stringResource(R.string.action_mark_paid))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(InvoiceDetailEvent.PaymentDismissed) }, enabled = !state.isRecording) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun RecordPaymentDialog(
    invoice: Invoice,
    dialog: PaymentDialog.RecordPayment,
    state: InvoiceDetailUiState,
    onEvent: (InvoiceDetailEvent) -> Unit,
) {
    val balance = formatPesos(invoice.balanceCentavos)
    val error = dialog.error?.let { paymentErrorText(it, balance) }
    AlertDialog(
        onDismissRequest = { onEvent(InvoiceDetailEvent.PaymentDismissed) },
        title = { Text(stringResource(R.string.record_payment_title, invoice.invoiceNumber)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = dialog.amount,
                    onValueChange = { onEvent(InvoiceDetailEvent.PaymentAmountChanged(it)) },
                    label = { Text(stringResource(R.string.field_amount)) },
                    prefix = { Text(stringResource(R.string.peso_sign)) },
                    supportingText = { Text(error ?: stringResource(R.string.record_payment_hint, balance)) },
                    isError = error != null,
                    enabled = !state.isRecording,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.paymentFailed) PaymentFailedText()
                PaymentDetailsFields(dialog.details, enabled = !state.isRecording, onEvent = onEvent)
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(InvoiceDetailEvent.PaymentConfirmed) }, enabled = !state.isRecording) {
                Text(stringResource(R.string.action_record))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(InvoiceDetailEvent.PaymentDismissed) }, enabled = !state.isRecording) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** How it was paid: one method at most (tap again to clear), then reference and note. */
@Composable
private fun PaymentDetailsFields(details: PaymentDetailsInput, enabled: Boolean, onEvent: (InvoiceDetailEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.payment_method_label), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaymentMethod.entries.forEach { method ->
                val selected = details.method == method
                FilterChip(
                    selected = selected,
                    onClick = { onEvent(InvoiceDetailEvent.PaymentMethodSelected(if (selected) null else method)) },
                    label = { Text(paymentMethodLabel(method)) },
                    enabled = enabled,
                )
            }
        }
        OutlinedTextField(
            value = details.reference,
            onValueChange = { onEvent(InvoiceDetailEvent.PaymentReferenceChanged(it)) },
            label = { Text(stringResource(R.string.field_payment_reference)) },
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = details.note,
            onValueChange = { onEvent(InvoiceDetailEvent.PaymentNoteChanged(it)) },
            label = { Text(stringResource(R.string.field_payment_note)) },
            enabled = enabled,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReversePaymentDialog(
    payment: Payment,
    dialog: ReversalDialog,
    isUpdating: Boolean,
    onEvent: (InvoiceDetailEvent) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onEvent(InvoiceDetailEvent.ReversalDismissed) },
        title = { Text(stringResource(R.string.reverse_payment_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        R.string.reverse_payment_message,
                        formatPesos(payment.amountCentavos),
                        formatDate(paidOnDate(payment.recordedAt)),
                    ),
                )
                ReasonField(dialog.reason, dialog.reasonMissing, enabled = !isUpdating) {
                    onEvent(InvoiceDetailEvent.ReversalReasonChanged(it))
                }
                if (dialog.failed) ErrorText(stringResource(R.string.reverse_payment_failed))
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(InvoiceDetailEvent.ReversalConfirmed) }, enabled = !isUpdating) {
                Text(stringResource(R.string.action_reverse_payment_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(InvoiceDetailEvent.ReversalDismissed) }, enabled = !isUpdating) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** Voiding asks for a reason; an invoice with payments on it is told to reverse them first. */
@Composable
private fun VoidInvoiceDialog(invoice: Invoice, dialog: VoidDialog, isUpdating: Boolean, onEvent: (InvoiceDetailEvent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onEvent(InvoiceDetailEvent.VoidDismissed) },
        title = { Text(stringResource(R.string.void_title, invoice.invoiceNumber)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (invoice.canVoid) {
                    Text(stringResource(R.string.void_message))
                    ReasonField(dialog.reason, dialog.reasonMissing, enabled = !isUpdating) {
                        onEvent(InvoiceDetailEvent.VoidReasonChanged(it))
                    }
                    if (dialog.failed) ErrorText(stringResource(R.string.void_failed))
                } else {
                    Text(stringResource(R.string.void_has_payments, invoice.invoiceNumber))
                }
            }
        },
        confirmButton = {
            if (invoice.canVoid) {
                TextButton(onClick = { onEvent(InvoiceDetailEvent.VoidConfirmed) }, enabled = !isUpdating) {
                    Text(stringResource(R.string.action_void_invoice))
                }
            } else {
                TextButton(onClick = { onEvent(InvoiceDetailEvent.VoidDismissed) }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
        dismissButton = if (invoice.canVoid) {
            {
                TextButton(onClick = { onEvent(InvoiceDetailEvent.VoidDismissed) }, enabled = !isUpdating) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun ReasonField(reason: String, missing: Boolean, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = reason,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.field_reason)) },
        supportingText = if (missing) ({ Text(stringResource(R.string.error_reason_required)) }) else null,
        isError = missing,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun paymentErrorText(error: PaymentAmountError, balance: String): String = when (error) {
    PaymentAmountError.Required -> stringResource(R.string.error_amount_required)
    PaymentAmountError.InvalidFormat -> stringResource(R.string.error_amount_format)
    PaymentAmountError.TooManyDecimals -> stringResource(R.string.error_amount_decimals)
    PaymentAmountError.NotPositive -> stringResource(R.string.error_amount_positive)
    PaymentAmountError.ExceedsBalance -> stringResource(R.string.error_payment_exceeds_balance, balance)
}

@Composable
private fun PaymentFailedText() = ErrorText(stringResource(R.string.payment_failed))

@Composable
private fun ErrorText(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * A label and its value, read together by screen readers: side by side, or [stacked] label over
 * value when there isn't room.
 */
@Composable
private fun DetailRow(label: String, value: String, emphasized: Boolean = false, stacked: Boolean = false, struck: Boolean = false) {
    val labelText: @Composable () -> Unit = {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val baseStyle = if (emphasized) MaterialTheme.typography.titleMedium.tabularFigures else MaterialTheme.typography.bodyLarge
    // A struck-through value no longer counts, such as a reversed payment.
    val valueStyle = if (struck) baseStyle.copy(textDecoration = TextDecoration.LineThrough) else baseStyle
    val merged = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    if (stacked) {
        Column(merged, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            labelText()
            Text(value, style = valueStyle)
        }
    } else {
        Row(merged, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            labelText()
            Text(text = value, style = valueStyle, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

/** The dashed line where a receipt would tear. */
@Composable
private fun TearLine() {
    val color = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color = color,
            start = Offset(0f, center.y),
            end = Offset(size.width, center.y),
            strokeWidth = size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
        )
    }
}

private val previewInvoice = Invoice(
    id = 1,
    invoiceNumber = "INV-2027-001",
    clientName = "Sample Design Studio",
    amountCentavos = 250_050,
    dueDate = LocalDate.of(2027, 1, 15),
)

@Preview(name = "Unpaid", widthDp = 360)
@Composable
private fun UnpaidPreview() {
    InvoiceTrackerTheme(dynamicColor = false) {
        InvoiceDetailScreen(InvoiceDetailUiState(DetailContent.Loaded(previewInvoice, PaymentStatus.Unpaid)), {}, {}, {})
    }
}

@Preview(name = "Paid, tablet", widthDp = 840, heightDp = 600)
@Composable
private fun PaidPreview() {
    InvoiceTrackerTheme(dynamicColor = false) {
        val paid = previewInvoice.copy(
            payments = listOf(
                Payment(1, 100_000, Instant.parse("2027-01-05T02:00:00Z")),
                Payment(2, 150_050, Instant.parse("2027-01-10T02:00:00Z")),
            ),
        )
        InvoiceDetailScreen(InvoiceDetailUiState(DetailContent.Loaded(paid, PaymentStatus.Paid)), {}, {}, {})
    }
}
