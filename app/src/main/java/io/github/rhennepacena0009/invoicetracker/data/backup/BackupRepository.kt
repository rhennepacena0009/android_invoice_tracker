package io.github.rhennepacena0009.invoicetracker.data.backup

import android.content.ContentResolver
import android.net.Uri
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant

/** Why a backup couldn't be read. None of these change anything on the phone. */
enum class BackupProblem { NotABackup, NewerVersion, Damaged, TooLarge, Unreadable, WrongPassword }

/** A password-protected backup, waiting for its password. */
class LockedBackup internal constructor(internal val envelope: BackupEnvelope.Encrypted)

/** A backup that has been read and checked, ready to restore. */
class LoadedBackup internal constructor(internal val payload: BackupPayload) {
    val exportedAt: Instant get() = Instant.ofEpochMilli(payload.exportedAtMillis)
    val invoiceCount: Int get() = payload.snapshot.invoices.size
    val paymentCount: Int get() = payload.snapshot.payments.size
}

sealed interface ReadResult {
    data class Loaded(val backup: LoadedBackup) : ReadResult
    data class NeedsPassword(val backup: LockedBackup) : ReadResult
    data class Failed(val problem: BackupProblem) : ReadResult
}

sealed interface ExportResult {
    data class Saved(val invoiceCount: Int) : ExportResult
    data object Failed : ExportResult
}

sealed interface RestoreResult {
    data class Restored(val invoiceCount: Int) : RestoreResult

    /** Nothing on the phone changed. */
    data object Failed : RestoreResult
}

/**
 * Saving every record to a file the user picks, and putting a file's records back.
 *
 * A restore replaces everything, but first keeps what was there in a "safety copy" in app-private
 * storage, so the last restore can be undone. The safety copy is excluded from Android backup and
 * device transfer, like the database.
 */
interface BackupRepository {
    /** The current number of invoices, so the user knows what a restore would replace. */
    suspend fun currentInvoiceCount(): Int

    /** When the safety copy from the last restore was made, or null if there is none. */
    suspend fun safetyCopySavedAt(): Instant?

    /** [password] null or empty: saved without encryption. The caller should clear the array afterwards. */
    suspend fun export(target: Uri, password: CharArray?): ExportResult

    suspend fun read(source: Uri): ReadResult

    suspend fun unlock(backup: LockedBackup, password: CharArray): ReadResult

    suspend fun restore(backup: LoadedBackup): RestoreResult

    suspend fun undoLastRestore(): RestoreResult
}

/** Opens the files the user picked. A seam, so tests can use plain files. */
interface DocumentStreams {
    fun openInput(uri: Uri): InputStream
    fun openOutput(uri: Uri): OutputStream
}

class ContentResolverStreams(private val resolver: ContentResolver) : DocumentStreams {
    override fun openInput(uri: Uri): InputStream =
        resolver.openInputStream(uri) ?: throw FileNotFoundException("no input stream")

    /** "wt" truncates, so nothing of an older file survives past the new end. Some providers only offer "w". */
    override fun openOutput(uri: Uri): OutputStream =
        try {
            resolver.openOutputStream(uri, "wt")
        } catch (_: IllegalArgumentException) {
            resolver.openOutputStream(uri, "w")
        } catch (_: FileNotFoundException) {
            resolver.openOutputStream(uri, "w")
        } ?: throw FileNotFoundException("no output stream")
}

class LocalBackupRepository(
    private val dao: InvoiceDao,
    private val streams: DocumentStreams,
    /** App-private folder for the safety copy. */
    private val safetyDir: File,
    private val clock: Clock,
    private val appVersion: String,
    private val iterations: Int = BackupCrypto.DEFAULT_ITERATIONS,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : BackupRepository {

    private val safetyFile get() = File(safetyDir, SAFETY_FILE_NAME)

    override suspend fun currentInvoiceCount(): Int = dao.invoiceCount()

    override suspend fun safetyCopySavedAt(): Instant? = withContext(io) {
        safetyFile.takeIf { it.isFile }?.let { Instant.ofEpochMilli(it.lastModified()) }
    }

    override suspend fun export(target: Uri, password: CharArray?): ExportResult = failingAs(ExportResult.Failed) {
        val payload = BackupPayload(clock.millis(), appVersion, dao.snapshot())
        val bytes = withContext(io) {
            if (password == null || password.isEmpty()) {
                BackupCodec.encodePlain(payload)
            } else {
                val (header, ciphertext) = BackupCrypto.encrypt(BackupCodec.encodePayload(payload), password, iterations)
                BackupCodec.encodeEncrypted(header, ciphertext)
            }
        }
        withContext(io) { streams.openOutput(target).use { it.write(bytes) } }
        ExportResult.Saved(payload.snapshot.invoices.size)
    }

    override suspend fun read(source: Uri): ReadResult = withContext(io) {
        val bytes = try {
            streams.openInput(source).use { it.readCapped() }
        } catch (_: TooLargeException) {
            return@withContext ReadResult.Failed(BackupProblem.TooLarge)
        } catch (_: IOException) {
            return@withContext ReadResult.Failed(BackupProblem.Unreadable)
        } catch (_: SecurityException) {
            return@withContext ReadResult.Failed(BackupProblem.Unreadable)
        }
        decoding {
            when (val envelope = BackupCodec.decodeEnvelope(bytes)) {
                is BackupEnvelope.Plain -> checked(envelope.payload)
                is BackupEnvelope.Encrypted -> ReadResult.NeedsPassword(LockedBackup(envelope))
            }
        }
    }

    override suspend fun unlock(backup: LockedBackup, password: CharArray): ReadResult = withContext(io) {
        val plaintext = try {
            BackupCrypto.decrypt(backup.envelope.header, backup.envelope.ciphertext, password)
        } catch (_: WrongPasswordException) {
            return@withContext ReadResult.Failed(BackupProblem.WrongPassword)
        }
        decoding { checked(BackupCodec.decodePayload(plaintext)) }
    }

    override suspend fun restore(backup: LoadedBackup): RestoreResult = failingAs(RestoreResult.Failed) {
        // The safety copy is written in full before anything is replaced. If writing it fails,
        // nothing is replaced.
        val current = BackupPayload(clock.millis(), appVersion, dao.snapshot())
        withContext(io) { writeSafetyCopy(BackupCodec.encodePlain(current)) }
        dao.replaceAll(backup.payload.snapshot)
        RestoreResult.Restored(backup.invoiceCount)
    }

    override suspend fun undoLastRestore(): RestoreResult = failingAs(RestoreResult.Failed) {
        val payload = withContext(io) {
            val envelope = BackupCodec.decodeEnvelope(safetyFile.readBytes()) as BackupEnvelope.Plain
            envelope.payload.also { check(BackupValidator.problem(it.snapshot) == null) }
        }
        dao.replaceAll(payload.snapshot)
        withContext(io) { safetyFile.delete() }
        RestoreResult.Restored(payload.snapshot.invoices.size)
    }

    private fun checked(payload: BackupPayload): ReadResult =
        if (BackupValidator.problem(payload.snapshot) == null) ReadResult.Loaded(LoadedBackup(payload))
        else ReadResult.Failed(BackupProblem.Damaged)

    private inline fun decoding(read: () -> ReadResult): ReadResult =
        try {
            read()
        } catch (_: NewerBackupException) {
            ReadResult.Failed(BackupProblem.NewerVersion)
        } catch (_: NotABackupException) {
            ReadResult.Failed(BackupProblem.NotABackup)
        } catch (_: BackupFormatException) {
            ReadResult.Failed(BackupProblem.Damaged)
        }

    /** Written beside, then renamed over, so a failure halfway never leaves half a safety copy. */
    private fun writeSafetyCopy(bytes: ByteArray) {
        if (!safetyDir.isDirectory && !safetyDir.mkdirs()) throw IOException("can't create safety folder")
        val temp = File(safetyDir, "$SAFETY_FILE_NAME.tmp")
        temp.outputStream().use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        if (!temp.renameTo(safetyFile)) {
            temp.delete()
            throw IOException("can't move safety copy into place")
        }
    }

    /** Unexpected failures become [failure]; cancellation always propagates. */
    private suspend fun <T> failingAs(failure: T, block: suspend () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure
        }

    private class TooLargeException : IOException("file too large")

    private fun InputStream.readCapped(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
            if (out.size() > MAX_FILE_BYTES) throw TooLargeException()
        }
        return out.toByteArray()
    }

    companion object {
        const val SAFETY_DIR_NAME = "restore-safety"
        const val SAFETY_FILE_NAME = "before-last-restore.json"

        /** Far above any real backup (about 400 bytes per invoice), small enough to read safely. */
        const val MAX_FILE_BYTES = 64 * 1024 * 1024
    }
}
