package io.github.rhennepacena0009.invoicetracker.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.AmountError
import io.github.rhennepacena0009.invoicetracker.model.ClientNameError
import io.github.rhennepacena0009.invoicetracker.model.DueDateError
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormErrors
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormFields
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumberError
import io.github.rhennepacena0009.invoicetracker.model.MaxClientNameLength
import io.github.rhennepacena0009.invoicetracker.ui.common.BackTopAppBar
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.MaxSheetWidth
import io.github.rhennepacena0009.invoicetracker.ui.common.StatusMessage
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import io.github.rhennepacena0009.invoicetracker.ui.theme.tabularFigures
import java.time.LocalDate

@Composable
fun InvoiceEditorRoute(
    invoiceId: Long?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InvoiceEditorViewModel = viewModel(factory = InvoiceEditorViewModel.factory(invoiceId)),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.isFinished) {
        if (state.isFinished) onDone()
    }
    InvoiceEditorScreen(state = state, onEvent = viewModel::onEvent, modifier = modifier)
}

@Composable
fun InvoiceEditorScreen(
    state: InvoiceEditorUiState,
    onEvent: (InvoiceEditorEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Only intercept system Back when there is something to lose; otherwise predictive back works as usual.
    BackHandler(enabled = (state.hasUnsavedChanges || state.isSaving || state.isSaved) && !state.isFinished) {
        onEvent(InvoiceEditorEvent.BackClicked)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            BackTopAppBar(
                title = stringResource(if (state.isEditing) R.string.editor_title_edit else R.string.editor_title_new),
                onBack = { onEvent(InvoiceEditorEvent.BackClicked) },
            )
        },
    ) { innerPadding ->
        CenteredContent(Modifier.padding(innerPadding), maxWidth = MaxSheetWidth) {
            when (state.loadState) {
                EditorLoadState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                EditorLoadState.NotFound -> StatusMessage(
                    title = stringResource(R.string.invoice_not_found),
                    actionLabel = stringResource(R.string.action_back),
                    onAction = { onEvent(InvoiceEditorEvent.BackClicked) },
                    modifier = Modifier.align(Alignment.Center),
                )
                EditorLoadState.Locked, EditorLoadState.Void -> StatusMessage(
                    title = stringResource(
                        if (state.loadState == EditorLoadState.Void) R.string.invoice_void_read_only else R.string.invoice_locked_read_only,
                    ),
                    icon = R.drawable.ic_lock,
                    actionLabel = stringResource(R.string.action_back),
                    onAction = { onEvent(InvoiceEditorEvent.BackClicked) },
                    modifier = Modifier.align(Alignment.Center),
                )
                EditorLoadState.Failed -> StatusMessage(
                    title = stringResource(R.string.invoice_load_error),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { onEvent(InvoiceEditorEvent.RetryLoadClicked) },
                    modifier = Modifier.align(Alignment.Center),
                )
                EditorLoadState.Ready -> InvoiceForm(state, onEvent)
            }
        }
    }

    if (state.showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { onEvent(InvoiceEditorEvent.DiscardDismissed) },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_message)) },
            confirmButton = {
                TextButton(onClick = { onEvent(InvoiceEditorEvent.DiscardConfirmed) }) {
                    Text(stringResource(R.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(InvoiceEditorEvent.DiscardDismissed) }) {
                    Text(stringResource(R.string.action_keep_editing))
                }
            },
        )
    }
}

@Composable
private fun InvoiceForm(state: InvoiceEditorUiState, onEvent: (InvoiceEditorEvent) -> Unit) {
    val fields = state.fields
    val errors = state.errors
    val enabled = !state.isSaving && !state.isSaved && !state.rejectedAsLocked

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // The same paper as the invoice it becomes.
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fields.invoiceNumber,
                    onValueChange = { onEvent(InvoiceEditorEvent.InvoiceNumberChanged(it)) },
                    label = { Text(stringResource(R.string.field_invoice_number)) },
                    isError = errors.invoiceNumber != null,
                    supportingText = errors.invoiceNumber?.let { { Text(it.message()) } },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    colors = formFieldColors(),
                    enabled = enabled,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fields.clientName,
                    onValueChange = { onEvent(InvoiceEditorEvent.ClientNameChanged(it)) },
                    label = { Text(stringResource(R.string.field_client_name)) },
                    isError = errors.clientName != null,
                    supportingText = errors.clientName?.let { { Text(it.message()) } },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    colors = formFieldColors(),
                    enabled = enabled,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fields.amount,
                    onValueChange = { onEvent(InvoiceEditorEvent.AmountChanged(it)) },
                    label = { Text(stringResource(R.string.field_amount)) },
                    prefix = { Text(stringResource(R.string.peso_sign), style = MaterialTheme.typography.headlineSmall) },
                    textStyle = MaterialTheme.typography.headlineSmall.tabularFigures,
                    isError = errors.amount != null,
                    supportingText = {
                        Text(stringResource(errors.amount?.messageRes() ?: R.string.field_amount_hint))
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    colors = formFieldColors(),
                    enabled = enabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                DueDateField(
                    dueDate = fields.dueDate,
                    error = errors.dueDate,
                    enabled = enabled,
                    onDateSelected = { onEvent(InvoiceEditorEvent.DueDateSelected(it)) },
                )
            }
        }

        if (state.saveFailed) {
            Text(
                text = stringResource(R.string.save_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (state.rejectedAsLocked) {
            Text(
                text = stringResource(R.string.save_rejected_locked),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Button(
                onClick = { onEvent(InvoiceEditorEvent.BackClicked) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.action_back), style = MaterialTheme.typography.titleMedium)
            }
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Nothing left to cancel once saved; making room also centers the check.
            // It fades before it shrinks, so the word isn't seen being cut off.
            AnimatedVisibility(
                visible = !state.isSaved,
                exit = fadeOut(tween(durationMillis = 100)) + shrinkHorizontally(tween(durationMillis = 200, delayMillis = 100)),
            ) {
                TextButton(
                    onClick = { onEvent(InvoiceEditorEvent.BackClicked) },
                    enabled = enabled,
                    modifier = Modifier.padding(end = 8.dp).heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
            SaveButton(
                status = when {
                    state.isSaved -> SaveStatus.Saved
                    state.isSaving -> SaveStatus.Saving
                    else -> SaveStatus.Idle
                },
                enabled = enabled,
                onClick = { onEvent(InvoiceEditorEvent.SaveClicked) },
                onSavedShown = { onEvent(InvoiceEditorEvent.SavedShown) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Locked fields keep readable text: a draft that couldn't be saved is still worth reading. */
@Composable
private fun formFieldColors(): TextFieldColors {
    val locked = MaterialTheme.colorScheme.onSurfaceVariant
    return OutlinedTextFieldDefaults.colors(
        disabledTextColor = locked,
        disabledLabelColor = locked,
        disabledPrefixColor = locked,
        disabledSupportingTextColor = locked,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DueDateField(
    dueDate: LocalDate?,
    error: DueDateError?,
    enabled: Boolean,
    onDateSelected: (LocalDate) -> Unit,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }

    // A read-only field that opens the picker when tapped; the calendar button covers keyboard and TalkBack users.
    val interactionSource = remember { MutableInteractionSource() }
    LaunchedEffect(interactionSource, enabled) {
        interactionSource.interactions.collect { if (enabled && it is PressInteraction.Release) showPicker = true }
    }
    OutlinedTextField(
        value = dueDate?.let { formatDate(it) }.orEmpty(),
        onValueChange = {},
        readOnly = true,
        label = { Text(stringResource(R.string.field_due_date)) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(R.string.error_due_date_required)) } },
        trailingIcon = {
            IconButton(onClick = { showPicker = true }, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_calendar), contentDescription = stringResource(R.string.action_choose_due_date))
            }
        },
        enabled = enabled,
        interactionSource = interactionSource,
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        colors = formFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )

    if (showPicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = dueDate?.toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onDateSelected(pickerMillisToDate(it)) }
                        showPicker = false
                    },
                    enabled = pickerState.selectedDateMillis != null,
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun InvoiceNumberError.message(): String = when (this) {
    InvoiceNumberError.Required -> stringResource(R.string.error_invoice_number_required)
    InvoiceNumberError.TooLong -> tooLongMessage(InvoiceNumber.MaxLength)
    InvoiceNumberError.Duplicate -> stringResource(R.string.error_invoice_number_duplicate)
}

@Composable
private fun ClientNameError.message(): String = when (this) {
    ClientNameError.Required -> stringResource(R.string.error_client_name_required)
    ClientNameError.TooLong -> tooLongMessage(MaxClientNameLength)
}

@Composable
private fun tooLongMessage(maxLength: Int): String =
    pluralStringResource(R.plurals.error_text_too_long, maxLength, maxLength)

private fun AmountError.messageRes() = when (this) {
    AmountError.Required -> R.string.error_amount_required
    AmountError.InvalidFormat -> R.string.error_amount_format
    AmountError.TooManyDecimals -> R.string.error_amount_decimals
    AmountError.NotPositive -> R.string.error_amount_positive
    AmountError.TooLarge -> R.string.error_amount_too_large
}

@Preview(showBackground = true)
@Composable
private fun InvoiceEditorPreview() {
    InvoiceTrackerTheme(dynamicColor = false) {
        InvoiceEditorScreen(
            state = InvoiceEditorUiState(
                isEditing = false,
                fields = InvoiceFormFields("INV-001", "Sample Studio", "2500.001", LocalDate.of(2027, 1, 15)),
                errors = InvoiceFormErrors(amount = AmountError.TooManyDecimals),
            ),
            onEvent = {},
        )
    }
}
