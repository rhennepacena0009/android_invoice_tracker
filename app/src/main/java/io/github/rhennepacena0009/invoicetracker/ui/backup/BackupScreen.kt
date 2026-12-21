package io.github.rhennepacena0009.invoicetracker.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupProblem
import io.github.rhennepacena0009.invoicetracker.ui.common.BackTopAppBar
import io.github.rhennepacena0009.invoicetracker.ui.common.CenteredContent
import io.github.rhennepacena0009.invoicetracker.ui.common.MaxSheetWidth
import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.paidOnDate
import kotlinx.coroutines.flow.drop

/** Backups are read as JSON, but cloud providers label files differently, so a few types are offered. */
private val BackupMimeTypes = arrayOf("application/json", "text/plain", "application/octet-stream")

@Composable
fun BackupRoute(onBack: () -> Unit, viewModel: BackupViewModel = viewModel(factory = BackupViewModel.Factory)) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        viewModel.onEvent(BackupEvent.ExportTargetChosen(uri))
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onEvent(BackupEvent.SourceChosen(uri))
    }
    // The save dialog opens once per request, not again after rotation.
    val step = state.step
    LaunchedEffect(step) {
        if (step is BackupStep.AwaitingExportTarget && !step.opened) {
            viewModel.onEvent(BackupEvent.ExportPickerOpened)
            saveLauncher.launch(step.fileName)
        }
    }
    BackupScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onChooseSource = { openLauncher.launch(BackupMimeTypes) },
        onBack = onBack,
    )
}

@Composable
fun BackupScreen(
    state: BackupUiState,
    onEvent: (BackupEvent) -> Unit,
    onChooseSource: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val message = state.message
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(messageText(message, resources))
            onEvent(BackupEvent.MessageShown)
        }
    }
    val idle = state.step == BackupStep.Idle

    Scaffold(
        modifier = modifier,
        topBar = { BackTopAppBar(title = stringResource(R.string.backup_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        CenteredContent(Modifier.padding(innerPadding), maxWidth = MaxSheetWidth) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.backup_intro), style = MaterialTheme.typography.bodyLarge)
                WorkingIndicator(state.step)
                Section(title = stringResource(R.string.backup_save_title), body = stringResource(R.string.backup_save_body)) {
                    Button(
                        onClick = { onEvent(BackupEvent.SaveClicked) },
                        enabled = idle,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.action_save_backup)) }
                }
                Section(title = stringResource(R.string.backup_restore_title), body = stringResource(R.string.backup_restore_body)) {
                    OutlinedButton(
                        onClick = onChooseSource,
                        enabled = idle,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.action_restore_backup)) }
                }
                state.safetyCopySavedAt?.let { savedAt ->
                    Section(
                        title = stringResource(R.string.backup_undo_title),
                        body = stringResource(R.string.backup_undo_body, formatDate(paidOnDate(savedAt))),
                    ) {
                        TextButton(
                            onClick = { onEvent(BackupEvent.UndoClicked) },
                            enabled = idle,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.action_undo_restore)) }
                    }
                }
            }
        }
    }

    when (val step = state.step) {
        is BackupStep.ChoosingPassword -> ChoosePasswordDialog(step, onEvent)
        is BackupStep.EnteringPassword -> UnlockDialog(step, onEvent)
        is BackupStep.ConfirmingRestore -> ConfirmDialog(
            title = stringResource(R.string.restore_confirm_title),
            message = stringResource(
                R.string.restore_confirm_message,
                formatDate(paidOnDate(step.exportedAt)),
                pluralStringResource(R.plurals.invoice_count, step.invoiceCount, step.invoiceCount),
                pluralStringResource(R.plurals.payment_count, step.paymentCount, step.paymentCount),
                pluralStringResource(R.plurals.invoice_count, step.currentInvoiceCount, step.currentInvoiceCount),
            ),
            confirmLabel = stringResource(R.string.action_restore),
            onConfirm = { onEvent(BackupEvent.RestoreConfirmed) },
            onDismiss = { onEvent(BackupEvent.Dismissed) },
        )
        is BackupStep.ConfirmingUndo -> ConfirmDialog(
            title = stringResource(R.string.undo_restore_title),
            message = stringResource(
                R.string.undo_restore_message,
                pluralStringResource(R.plurals.invoice_count, step.currentInvoiceCount, step.currentInvoiceCount),
            ),
            confirmLabel = stringResource(R.string.action_undo_restore),
            onConfirm = { onEvent(BackupEvent.UndoConfirmed) },
            onDismiss = { onEvent(BackupEvent.Dismissed) },
        )
        else -> Unit
    }
}

@Composable
private fun Section(title: String, body: String, action: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            action()
        }
    }
}

@Composable
private fun WorkingIndicator(step: BackupStep) {
    val label = when (step) {
        BackupStep.Saving -> R.string.backup_saving
        BackupStep.Reading -> R.string.backup_reading
        BackupStep.Restoring -> R.string.backup_restoring
        else -> return
    }
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun ChoosePasswordDialog(step: BackupStep.ChoosingPassword, onEvent: (BackupEvent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onEvent(BackupEvent.Dismissed) },
        title = { Text(stringResource(R.string.backup_password_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.backup_password_message))
                PasswordField(
                    value = step.password,
                    label = stringResource(R.string.field_password),
                    error = if (step.error == PasswordError.TooShort) stringResource(R.string.error_password_short) else null,
                    imeAction = ImeAction.Next,
                    onChange = { onEvent(BackupEvent.PasswordChanged(it)) },
                )
                PasswordField(
                    value = step.repeat,
                    label = stringResource(R.string.field_password_repeat),
                    error = if (step.error == PasswordError.Mismatch) stringResource(R.string.error_password_mismatch) else null,
                    imeAction = ImeAction.Done,
                    onChange = { onEvent(BackupEvent.RepeatChanged(it)) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(BackupEvent.PasswordConfirmed) }) { Text(stringResource(R.string.action_continue)) }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(BackupEvent.Dismissed) }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun UnlockDialog(step: BackupStep.EnteringPassword, onEvent: (BackupEvent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onEvent(BackupEvent.Dismissed) },
        title = { Text(stringResource(R.string.backup_unlock_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PasswordField(
                    value = step.password,
                    label = stringResource(R.string.field_password),
                    error = if (step.wrong) stringResource(R.string.error_password_wrong) else null,
                    imeAction = ImeAction.Done,
                    enabled = !step.checking,
                    onChange = { onEvent(BackupEvent.UnlockPasswordChanged(it)) },
                )
                if (step.checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(BackupEvent.UnlockConfirmed) }, enabled = !step.checking && step.password.isNotEmpty()) {
                Text(stringResource(R.string.action_unlock))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(BackupEvent.Dismissed) }, enabled = !step.checking) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun PasswordField(
    value: String,
    label: String,
    error: String?,
    imeAction: ImeAction,
    onChange: (String) -> Unit,
    enabled: Boolean = true,
) {
    // The secure field keeps its own text (and blocks copying it out); the ViewModel gets every change.
    // The dialog is new each time it opens, so starting from [value] is enough.
    val state = rememberTextFieldState(value)
    val latestOnChange by rememberUpdatedState(onChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.drop(1).collect { latestOnChange(it) }
    }
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        supportingText = error?.let { { Text(it) } },
        isError = error != null,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = imeAction),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private fun messageText(message: BackupMessage, resources: android.content.res.Resources): String {
    fun invoices(count: Int) = resources.getQuantityString(R.plurals.invoice_count, count, count)
    return when (message) {
        is BackupMessage.Saved -> resources.getString(R.string.backup_saved, invoices(message.invoiceCount))
        BackupMessage.SaveFailed -> resources.getString(R.string.backup_save_failed)
        is BackupMessage.Restored -> resources.getString(R.string.restore_done, invoices(message.invoiceCount))
        is BackupMessage.Undone -> resources.getString(R.string.undo_restore_done, invoices(message.invoiceCount))
        BackupMessage.RestoreFailed -> resources.getString(R.string.restore_failed)
        is BackupMessage.CouldNotRead -> resources.getString(
            when (message.problem) {
                BackupProblem.NotABackup -> R.string.restore_not_backup
                BackupProblem.NewerVersion -> R.string.restore_newer
                BackupProblem.Damaged, BackupProblem.WrongPassword -> R.string.restore_damaged
                BackupProblem.TooLarge -> R.string.restore_too_large
                BackupProblem.Unreadable -> R.string.restore_unreadable
            },
        )
    }
}
