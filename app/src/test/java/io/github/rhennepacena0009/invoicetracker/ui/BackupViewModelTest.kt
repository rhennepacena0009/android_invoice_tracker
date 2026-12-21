package io.github.rhennepacena0009.invoicetracker.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupEnvelope
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupPayload
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupProblem
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupRepository
import io.github.rhennepacena0009.invoicetracker.data.backup.EncryptionHeader
import io.github.rhennepacena0009.invoicetracker.data.backup.ExportResult
import io.github.rhennepacena0009.invoicetracker.data.backup.LoadedBackup
import io.github.rhennepacena0009.invoicetracker.data.backup.LockedBackup
import io.github.rhennepacena0009.invoicetracker.data.backup.ReadResult
import io.github.rhennepacena0009.invoicetracker.data.backup.RestoreResult
import io.github.rhennepacena0009.invoicetracker.data.local.DatabaseSnapshot
import io.github.rhennepacena0009.invoicetracker.testing.MainDispatcherRule
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupEvent
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupMessage
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupStep
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupViewModel
import io.github.rhennepacena0009.invoicetracker.ui.backup.PasswordError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** The backup screen's flows, against a scripted repository. Robolectric only for [Uri]. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class BackupViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), ZoneOffset.UTC)
    private val target = Uri.parse("content://docs/backup.json")
    private val repository = ScriptedBackups()

    @Test
    fun `a password must be long enough and typed twice the same, or left out entirely`() = runTest {
        val viewModel = BackupViewModel(repository, clock)
        viewModel.onEvent(BackupEvent.SaveClicked)

        viewModel.onEvent(BackupEvent.PasswordChanged("short"))
        viewModel.onEvent(BackupEvent.RepeatChanged("short"))
        viewModel.onEvent(BackupEvent.PasswordConfirmed)
        assertEquals(PasswordError.TooShort, (viewModel.uiState.value.step as BackupStep.ChoosingPassword).error)

        viewModel.onEvent(BackupEvent.PasswordChanged("long enough"))
        viewModel.onEvent(BackupEvent.PasswordConfirmed)
        assertEquals(PasswordError.Mismatch, (viewModel.uiState.value.step as BackupStep.ChoosingPassword).error)

        viewModel.onEvent(BackupEvent.PasswordChanged(""))
        viewModel.onEvent(BackupEvent.RepeatChanged(""))
        viewModel.onEvent(BackupEvent.PasswordConfirmed)
        assertEquals(BackupStep.AwaitingExportTarget("invoice-tracker-backup-2026-12-21.json"), viewModel.uiState.value.step)
    }

    @Test
    fun `saving passes the chosen password and reports the count`() = runTest {
        val viewModel = BackupViewModel(repository, clock)
        viewModel.onEvent(BackupEvent.SaveClicked)
        viewModel.onEvent(BackupEvent.PasswordChanged("correct horse"))
        viewModel.onEvent(BackupEvent.RepeatChanged("correct horse"))
        viewModel.onEvent(BackupEvent.PasswordConfirmed)
        viewModel.onEvent(BackupEvent.ExportPickerOpened)
        assertEquals(true, (viewModel.uiState.value.step as BackupStep.AwaitingExportTarget).opened)

        viewModel.onEvent(BackupEvent.ExportTargetChosen(target))

        assertEquals("correct horse", repository.exportedWith)
        assertEquals(BackupStep.Idle, viewModel.uiState.value.step)
        assertEquals(BackupMessage.Saved(3), viewModel.uiState.value.message)
    }

    @Test
    fun `backing out of the save dialog saves nothing`() = runTest {
        val viewModel = BackupViewModel(repository, clock)
        viewModel.onEvent(BackupEvent.SaveClicked)
        viewModel.onEvent(BackupEvent.PasswordConfirmed)

        viewModel.onEvent(BackupEvent.ExportTargetChosen(null))

        assertEquals(BackupStep.Idle, viewModel.uiState.value.step)
        assertEquals(0, repository.exports)
        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun `a password protected backup is unlocked, confirmed with counts, then restored`() = runTest {
        repository.readResult = ReadResult.NeedsPassword(repository.locked)
        val viewModel = BackupViewModel(repository, clock)

        viewModel.onEvent(BackupEvent.SourceChosen(target))
        assertEquals(BackupStep.EnteringPassword(), viewModel.uiState.value.step)

        viewModel.onEvent(BackupEvent.UnlockPasswordChanged("wrong"))
        viewModel.onEvent(BackupEvent.UnlockConfirmed)
        assertEquals(BackupStep.EnteringPassword("wrong", wrong = true), viewModel.uiState.value.step)

        viewModel.onEvent(BackupEvent.UnlockPasswordChanged("right"))
        viewModel.onEvent(BackupEvent.UnlockConfirmed)
        val confirm = viewModel.uiState.value.step as BackupStep.ConfirmingRestore
        assertEquals(5, confirm.currentInvoiceCount)
        assertEquals(0, repository.restores)

        viewModel.onEvent(BackupEvent.RestoreConfirmed)

        assertEquals(1, repository.restores)
        assertEquals(BackupMessage.Restored(0), viewModel.uiState.value.message)
        assertEquals(Instant.EPOCH, viewModel.uiState.value.safetyCopySavedAt)
    }

    @Test
    fun `a file that can't be used ends with its reason and restores nothing`() = runTest {
        repository.readResult = ReadResult.Failed(BackupProblem.NewerVersion)
        val viewModel = BackupViewModel(repository, clock)

        viewModel.onEvent(BackupEvent.SourceChosen(target))

        assertEquals(BackupStep.Idle, viewModel.uiState.value.step)
        assertEquals(BackupMessage.CouldNotRead(BackupProblem.NewerVersion), viewModel.uiState.value.message)
        assertEquals(0, repository.restores)
    }

    @Test
    fun `undo is offered only after a restore, and asks first`() = runTest {
        val viewModel = BackupViewModel(repository, clock)
        viewModel.onEvent(BackupEvent.UndoClicked)
        assertEquals(BackupStep.Idle, viewModel.uiState.value.step)

        repository.safetyCopy = Instant.EPOCH
        val withCopy = BackupViewModel(repository, clock)
        withCopy.onEvent(BackupEvent.UndoClicked)
        assertEquals(BackupStep.ConfirmingUndo(5), withCopy.uiState.value.step)

        withCopy.onEvent(BackupEvent.UndoConfirmed)
        assertEquals(BackupMessage.Undone(5), withCopy.uiState.value.message)
        assertNull(withCopy.uiState.value.safetyCopySavedAt)
    }

    @Test
    fun `a failed restore says nothing changed`() = runTest {
        repository.restoreResult = RestoreResult.Failed
        val viewModel = BackupViewModel(repository, clock)
        viewModel.onEvent(BackupEvent.SourceChosen(target))

        viewModel.onEvent(BackupEvent.RestoreConfirmed)

        assertEquals(BackupMessage.RestoreFailed, viewModel.uiState.value.message)
        assertTrue(viewModel.uiState.value.step == BackupStep.Idle)
    }

    /** Answers as scripted; backups themselves come from the real repository's tests. */
    private class ScriptedBackups : BackupRepository {
        val locked: LockedBackup = lockedBackup()
        private val loaded: LoadedBackup = emptyBackup()
        var readResult: ReadResult = ReadResult.Loaded(loaded)
        var restoreResult: RestoreResult = RestoreResult.Restored(0)
        var safetyCopy: Instant? = null
        var exportedWith: String? = null
        var exports = 0
        var restores = 0

        override suspend fun currentInvoiceCount() = 5
        override suspend fun safetyCopySavedAt() = safetyCopy
        override suspend fun export(target: Uri, password: CharArray?): ExportResult {
            exports++
            exportedWith = password?.concatToString()
            return ExportResult.Saved(3)
        }
        override suspend fun read(source: Uri) = readResult
        override suspend fun unlock(backup: LockedBackup, password: CharArray): ReadResult =
            if (password.concatToString() == "right") ReadResult.Loaded(loaded) else ReadResult.Failed(BackupProblem.WrongPassword)
        override suspend fun restore(backup: LoadedBackup): RestoreResult {
            restores++
            if (restoreResult is RestoreResult.Restored) safetyCopy = Instant.EPOCH
            return restoreResult
        }
        override suspend fun undoLastRestore(): RestoreResult {
            safetyCopy = null
            return RestoreResult.Restored(5)
        }
    }
}

private fun emptyBackup() = LoadedBackup(BackupPayload(0, "test", DatabaseSnapshot(emptyList(), emptyList(), emptyList())))

private fun lockedBackup() = LockedBackup(BackupEnvelope.Encrypted(EncryptionHeader(1, ByteArray(16), ByteArray(12)), ByteArray(0)))
