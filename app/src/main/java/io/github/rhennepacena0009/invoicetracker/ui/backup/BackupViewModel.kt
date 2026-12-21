package io.github.rhennepacena0009.invoicetracker.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupProblem
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupRepository
import io.github.rhennepacena0009.invoicetracker.data.backup.ExportResult
import io.github.rhennepacena0009.invoicetracker.data.backup.LoadedBackup
import io.github.rhennepacena0009.invoicetracker.data.backup.LockedBackup
import io.github.rhennepacena0009.invoicetracker.data.backup.ReadResult
import io.github.rhennepacena0009.invoicetracker.data.backup.RestoreResult
import io.github.rhennepacena0009.invoicetracker.ui.common.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

enum class PasswordError { TooShort, Mismatch }

/** Where the backup screen is in its flows. One step at a time; buttons are off while working. */
sealed interface BackupStep {
    data object Idle : BackupStep

    /** Saving: choose a password, or leave both fields empty for none. */
    data class ChoosingPassword(
        val password: String = "",
        val repeat: String = "",
        val error: PasswordError? = null,
    ) : BackupStep

    /** The system's save dialog should open (once: [opened] turns true when it has). */
    data class AwaitingExportTarget(val fileName: String, val opened: Boolean = false) : BackupStep
    data object Saving : BackupStep
    data object Reading : BackupStep

    /** The picked backup is encrypted. */
    data class EnteringPassword(val password: String = "", val wrong: Boolean = false, val checking: Boolean = false) : BackupStep
    data class ConfirmingRestore(
        val exportedAt: Instant,
        val invoiceCount: Int,
        val paymentCount: Int,
        val currentInvoiceCount: Int,
    ) : BackupStep
    data object Restoring : BackupStep
    data class ConfirmingUndo(val currentInvoiceCount: Int) : BackupStep
}

/** The outcome of the last action, shown once. */
sealed interface BackupMessage {
    data class Saved(val invoiceCount: Int) : BackupMessage
    data object SaveFailed : BackupMessage
    data class Restored(val invoiceCount: Int) : BackupMessage
    data class Undone(val invoiceCount: Int) : BackupMessage
    data object RestoreFailed : BackupMessage
    data class CouldNotRead(val problem: BackupProblem) : BackupMessage
}

data class BackupUiState(
    val step: BackupStep = BackupStep.Idle,
    /** When the undo copy was made, or null if there is nothing to undo. */
    val safetyCopySavedAt: Instant? = null,
    val message: BackupMessage? = null,
) {
    val isWorking: Boolean
        get() = step == BackupStep.Saving || step == BackupStep.Reading || step == BackupStep.Restoring ||
            (step as? BackupStep.EnteringPassword)?.checking == true
}

sealed interface BackupEvent {
    data object SaveClicked : BackupEvent
    data class PasswordChanged(val password: String) : BackupEvent
    data class RepeatChanged(val repeat: String) : BackupEvent
    data object PasswordConfirmed : BackupEvent
    data object ExportPickerOpened : BackupEvent

    /** Null when the user backed out of the save dialog. */
    data class ExportTargetChosen(val uri: Uri?) : BackupEvent

    /** Null when the user backed out of the file picker. */
    data class SourceChosen(val uri: Uri?) : BackupEvent
    data class UnlockPasswordChanged(val password: String) : BackupEvent
    data object UnlockConfirmed : BackupEvent
    data object RestoreConfirmed : BackupEvent
    data object UndoClicked : BackupEvent
    data object UndoConfirmed : BackupEvent
    data object Dismissed : BackupEvent
    data object MessageShown : BackupEvent
}

/**
 * Drives saving, restoring and undoing. Holds a picked backup only in memory, between reading it and
 * the user's confirmation; passwords are only in memory too, and only for as long as a step needs them.
 */
class BackupViewModel(
    private val repository: BackupRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    /** The password chosen for the next save; cleared once the save dialog closes. */
    private var exportPassword: CharArray? = null
    private var locked: LockedBackup? = null
    private var loaded: LoadedBackup? = null

    init {
        refreshSafetyCopy()
    }

    fun onEvent(event: BackupEvent) {
        val step = _uiState.value.step
        when (event) {
            BackupEvent.SaveClicked -> if (step == BackupStep.Idle) setStep(BackupStep.ChoosingPassword())
            is BackupEvent.PasswordChanged -> (step as? BackupStep.ChoosingPassword)?.let {
                setStep(it.copy(password = event.password, error = null))
            }
            is BackupEvent.RepeatChanged -> (step as? BackupStep.ChoosingPassword)?.let {
                setStep(it.copy(repeat = event.repeat, error = null))
            }
            BackupEvent.PasswordConfirmed -> (step as? BackupStep.ChoosingPassword)?.let(::confirmPassword)
            BackupEvent.ExportPickerOpened -> (step as? BackupStep.AwaitingExportTarget)?.let { setStep(it.copy(opened = true)) }
            is BackupEvent.ExportTargetChosen -> if (step is BackupStep.AwaitingExportTarget) {
                if (event.uri == null) {
                    clearExportPassword()
                    setStep(BackupStep.Idle)
                } else {
                    export(event.uri)
                }
            }
            is BackupEvent.SourceChosen -> if (step == BackupStep.Idle && event.uri != null) read(event.uri)
            is BackupEvent.UnlockPasswordChanged -> (step as? BackupStep.EnteringPassword)?.let {
                if (!it.checking) setStep(it.copy(password = event.password, wrong = false))
            }
            BackupEvent.UnlockConfirmed -> (step as? BackupStep.EnteringPassword)?.let(::unlock)
            BackupEvent.RestoreConfirmed -> if (step is BackupStep.ConfirmingRestore) restore()
            BackupEvent.UndoClicked -> if (step == BackupStep.Idle && _uiState.value.safetyCopySavedAt != null) {
                viewModelScope.launch {
                    val current = countOrNull() ?: return@launch
                    if (_uiState.value.step == BackupStep.Idle) setStep(BackupStep.ConfirmingUndo(current))
                }
            }
            BackupEvent.UndoConfirmed -> if (step is BackupStep.ConfirmingUndo) undo()
            BackupEvent.Dismissed -> if (!_uiState.value.isWorking && step !is BackupStep.AwaitingExportTarget) {
                clearExportPassword()
                locked = null
                loaded = null
                setStep(BackupStep.Idle)
            }
            BackupEvent.MessageShown -> _uiState.update { it.copy(message = null) }
        }
    }

    private fun confirmPassword(step: BackupStep.ChoosingPassword) {
        val error = when {
            step.password.isEmpty() && step.repeat.isEmpty() -> null
            step.password.length < MIN_PASSWORD_LENGTH -> PasswordError.TooShort
            step.password != step.repeat -> PasswordError.Mismatch
            else -> null
        }
        if (error != null) return setStep(step.copy(error = error))
        exportPassword = step.password.takeIf { it.isNotEmpty() }?.toCharArray()
        setStep(BackupStep.AwaitingExportTarget(fileName = "invoice-tracker-backup-${LocalDate.now(clock)}.json"))
    }

    private fun export(target: Uri) {
        setStep(BackupStep.Saving)
        viewModelScope.launch {
            val result = guarded(ExportResult.Failed) { repository.export(target, exportPassword) }
            clearExportPassword()
            finish(
                when (result) {
                    is ExportResult.Saved -> BackupMessage.Saved(result.invoiceCount)
                    ExportResult.Failed -> BackupMessage.SaveFailed
                },
            )
        }
    }

    private fun read(source: Uri) {
        setStep(BackupStep.Reading)
        viewModelScope.launch {
            val result = guarded(ReadResult.Failed(BackupProblem.Unreadable)) { repository.read(source) }
            handleRead(result)
        }
    }

    private fun unlock(step: BackupStep.EnteringPassword) {
        val backup = locked ?: return
        if (step.checking || step.password.isEmpty()) return
        setStep(step.copy(checking = true, wrong = false))
        viewModelScope.launch {
            val password = step.password.toCharArray()
            val result = try {
                guarded(ReadResult.Failed(BackupProblem.Damaged)) { repository.unlock(backup, password) }
            } finally {
                password.fill('\u0000')
            }
            if (result is ReadResult.Failed && result.problem == BackupProblem.WrongPassword) {
                setStep(BackupStep.EnteringPassword(password = step.password, wrong = true))
            } else {
                handleRead(result)
            }
        }
    }

    private suspend fun handleRead(result: ReadResult) {
        when (result) {
            is ReadResult.Loaded -> {
                locked = null
                loaded = result.backup
                val current = countOrNull() ?: return
                setStep(
                    BackupStep.ConfirmingRestore(
                        exportedAt = result.backup.exportedAt,
                        invoiceCount = result.backup.invoiceCount,
                        paymentCount = result.backup.paymentCount,
                        currentInvoiceCount = current,
                    ),
                )
            }
            is ReadResult.NeedsPassword -> {
                locked = result.backup
                setStep(BackupStep.EnteringPassword())
            }
            is ReadResult.Failed -> {
                locked = null
                finish(BackupMessage.CouldNotRead(result.problem))
            }
        }
    }

    private fun restore() {
        val backup = loaded ?: return
        setStep(BackupStep.Restoring)
        viewModelScope.launch {
            val result = guarded(RestoreResult.Failed) { repository.restore(backup) }
            loaded = null
            finish(
                when (result) {
                    is RestoreResult.Restored -> BackupMessage.Restored(result.invoiceCount)
                    RestoreResult.Failed -> BackupMessage.RestoreFailed
                },
            )
        }
    }

    private fun undo() {
        setStep(BackupStep.Restoring)
        viewModelScope.launch {
            val result = guarded(RestoreResult.Failed) { repository.undoLastRestore() }
            finish(
                when (result) {
                    is RestoreResult.Restored -> BackupMessage.Undone(result.invoiceCount)
                    RestoreResult.Failed -> BackupMessage.RestoreFailed
                },
            )
        }
    }

    /** Back to idle with a message, and the undo option brought up to date. */
    private fun finish(message: BackupMessage) {
        _uiState.update { it.copy(step = BackupStep.Idle, message = message) }
        refreshSafetyCopy()
    }

    private fun refreshSafetyCopy() {
        viewModelScope.launch {
            val savedAt = guarded(null) { repository.safetyCopySavedAt() }
            _uiState.update { it.copy(safetyCopySavedAt = savedAt) }
        }
    }

    /** The current invoice count; on failure, ends the flow with a message and returns null. */
    private suspend fun countOrNull(): Int? = guarded(null) { repository.currentInvoiceCount() }
        ?: null.also { finish(BackupMessage.RestoreFailed) }

    private fun setStep(step: BackupStep) = _uiState.update { it.copy(step = step) }

    private fun clearExportPassword() {
        exportPassword?.fill('\u0000')
        exportPassword = null
    }

    override fun onCleared() {
        clearExportPassword()
    }

    private suspend fun <T> guarded(failure: T, block: suspend () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure
        }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { BackupViewModel(appContainer.backupRepository, Clock.systemDefaultZone()) }
        }
    }
}
