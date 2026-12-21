package io.github.rhennepacena0009.invoicetracker.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.MutableClock
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.PaymentDetails
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Saving, reading, restoring and undoing, through a real Room database and real files. */
@RunWith(AndroidJUnit4::class)
class LocalBackupRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = MutableClock(Instant.parse("2026-12-21T03:00:00Z"))
    private lateinit var db: InvoiceDatabase
    private lateinit var invoices: RoomInvoiceRepository
    private lateinit var backups: LocalBackupRepository
    private lateinit var safetyDir: File

    /** Plain files stand in for the documents the system picker returns. */
    private val streams = object : DocumentStreams {
        override fun openInput(uri: Uri): InputStream = File(uri.path!!).inputStream()
        override fun openOutput(uri: Uri): OutputStream = File(uri.path!!).outputStream()
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, InvoiceDatabase::class.java).allowMainThreadQueries().build()
        invoices = RoomInvoiceRepository(db.invoiceDao(), clock) { ZoneOffset.UTC }
        safetyDir = File(folder.root, "restore-safety")
        backups = repository()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun aSavedBackupRestoresEveryInvoicePaymentReversalAndVoidExactly() = runTest {
        seed()
        val before = allInvoices()
        val file = uri("backup.json")

        assertEquals(ExportResult.Saved(3), backups.export(file, password = null))

        // Change everything, then restore.
        invoices.create(InvoiceInput("INV-NEW", "Mock Print Shop", 1, LocalDate.of(2027, 2, 1)))
        invoices.markPaid(1)
        val loaded = (backups.read(file) as ReadResult.Loaded).backup
        assertEquals(3, loaded.invoiceCount)
        assertEquals(3, loaded.paymentCount)
        assertEquals(clock.instant(), loaded.exportedAt)

        assertEquals(RestoreResult.Restored(3), backups.restore(loaded))

        assertEquals(before, allInvoices())
        // The rules still hold on restored data: the restored balance is exactly what can still be paid.
        assertEquals(PaymentResult.ExceedsBalance(150_050), invoices.recordPayment(1, 150_051))
    }

    @Test
    fun aRestoreCanBeUndoneOnce() = runTest {
        seed()
        val original = allInvoices()
        val file = uri("empty.json")
        val emptyDb = emptyDatabase()
        try {
            repository(emptyDb).export(file, password = null)
        } finally {
            emptyDb.close()
        }
        assertNull(backups.safetyCopySavedAt())

        backups.restore((backups.read(file) as ReadResult.Loaded).backup)
        assertTrue(allInvoices().isEmpty())
        assertNotNull(backups.safetyCopySavedAt())

        assertEquals(RestoreResult.Restored(3), backups.undoLastRestore())
        assertEquals(original, allInvoices())
        assertNull(backups.safetyCopySavedAt())
        assertEquals(RestoreResult.Failed, backups.undoLastRestore())
    }

    @Test
    fun aPasswordProtectedBackupNeedsItsPassword() = runTest {
        seed()
        val file = uri("locked.json")
        backups.export(file, "correct horse".toCharArray())
        assertFalse(File(file.path!!).readText().contains("Sample Studio"))

        val locked = (backups.read(file) as ReadResult.NeedsPassword).backup
        assertEquals(ReadResult.Failed(BackupProblem.WrongPassword), backups.unlock(locked, "wrong horse".toCharArray()))
        val loaded = backups.unlock(locked, "correct horse".toCharArray())

        assertEquals(3, (loaded as ReadResult.Loaded).backup.invoiceCount)
    }

    @Test
    fun aBadFileIsRefusedAndNothingOnThePhoneChanges() = runTest {
        seed()
        val before = allInvoices()

        File(folder.root, "notes.txt").writeText("shopping list")
        assertEquals(ReadResult.Failed(BackupProblem.NotABackup), backups.read(uri("notes.txt")))
        assertEquals(ReadResult.Failed(BackupProblem.Unreadable), backups.read(uri("missing.json")))

        // A well-formed backup that breaks a rule (a payment larger than its invoice).
        val good = uri("good.json")
        backups.export(good, password = null)
        val overpaid = File(good.path!!).readText().replace("\"amountCentavos\":100000", "\"amountCentavos\":900000")
        File(folder.root, "overpaid.json").writeText(overpaid)
        assertEquals(ReadResult.Failed(BackupProblem.Damaged), backups.read(uri("overpaid.json")))

        assertEquals(before, allInvoices())
        assertNull(backups.safetyCopySavedAt())
    }

    @Test
    fun ifTheSafetyCopyCantBeWrittenNothingIsReplaced() = runTest {
        seed()
        val before = allInvoices()
        val file = uri("backup.json")
        backups.export(file, password = null)
        val loaded = (backups.read(file) as ReadResult.Loaded).backup
        safetyDir.parentFile!!.mkdirs()
        safetyDir.writeText("a file where the folder should be") // mkdirs fails

        assertEquals(RestoreResult.Failed, backups.restore(loaded))
        assertEquals(before, allInvoices())
    }

    /** One paid in part with a GCash payment and a reversed one, one void, one unpaid. */
    private suspend fun seed() {
        val a = (invoices.create(InvoiceInput("INV-001", "Sample Studio", 250_050, LocalDate.of(2027, 1, 15))) as SaveResult.Saved).id
        invoices.recordPayment(a, 100_000, PaymentDetails(PaymentMethod.GCash, "REF-1", "First half"))
        val wrong = (invoices.recordPayment(a, 5_000) as PaymentResult.Recorded).paymentId
        invoices.reversePayment(wrong, "Typed twice")
        val b = (invoices.create(InvoiceInput("INV-002", "Example Bakery", 99_950, LocalDate.of(2026, 11, 1))) as SaveResult.Saved).id
        invoices.voidInvoice(b, "Duplicate")
        val c = (invoices.create(InvoiceInput("INV-003", "Demo Hardware", 1_000, LocalDate.of(2027, 3, 1))) as SaveResult.Saved).id
        invoices.recordPayment(c, 1_000, PaymentDetails(PaymentMethod.Cash))
    }

    private suspend fun allInvoices(): List<Invoice> = (1L..10L).mapNotNull { invoices.getInvoice(it) }

    private fun uri(name: String): Uri = Uri.fromFile(File(folder.root, name))

    private fun repository(database: InvoiceDatabase = db) = LocalBackupRepository(
        dao = database.invoiceDao(),
        streams = streams,
        safetyDir = safetyDir,
        clock = clock,
        appVersion = "1.2.0-test",
        iterations = 1_000,
    )

    private fun emptyDatabase(): InvoiceDatabase =
        Room.inMemoryDatabaseBuilder(context, InvoiceDatabase::class.java).allowMainThreadQueries().build()
}
