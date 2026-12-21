package io.github.rhennepacena0009.invoicetracker.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.local.DatabaseSnapshot
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentReversalEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The backup file format, its encryption and its validation, without a database. */
@RunWith(AndroidJUnit4::class)
class BackupCodecTest {

    @Test
    fun aPlainBackupReadsBackExactlyIncludingExtremeValuesAndNulls() {
        val payload = BackupPayload(1_798_761_600_123, "1.2.0", sampleSnapshot())

        val decoded = BackupCodec.decodeEnvelope(BackupCodec.encodePlain(payload))

        assertEquals(BackupEnvelope.Plain(payload), decoded)
    }

    @Test
    fun anEncryptedBackupReadsBackOnlyWithItsPassword() {
        val payload = BackupPayload(1, "1.2.0", sampleSnapshot())
        val (header, ciphertext) = BackupCrypto.encrypt(BackupCodec.encodePayload(payload), "correct horse".toCharArray(), iterations = 1_000)
        val file = BackupCodec.encodeEncrypted(header, ciphertext)

        // Nothing of the invoice data is readable in the file.
        val text = file.toString(Charsets.UTF_8)
        assertFalse(text.contains("Sample Studio"))
        assertFalse(text.contains("INV-001"))

        val envelope = BackupCodec.decodeEnvelope(file) as BackupEnvelope.Encrypted
        assertEquals(1_000, envelope.header.iterations)
        val plaintext = BackupCrypto.decrypt(envelope.header, envelope.ciphertext, "correct horse".toCharArray())
        assertEquals(payload, BackupCodec.decodePayload(plaintext))

        assertTrue(runCatching { BackupCrypto.decrypt(envelope.header, envelope.ciphertext, "wrong".toCharArray()) }.exceptionOrNull() is WrongPasswordException)
    }

    @Test
    fun aChangedByteInTheEncryptedPartIsCaughtNotDecryptedIntoGarbage() {
        val (header, ciphertext) = BackupCrypto.encrypt("{}".toByteArray(), "password1".toCharArray(), iterations = 1_000)
        ciphertext[0] = (ciphertext[0].toInt() xor 1).toByte()

        val error = runCatching { BackupCrypto.decrypt(header, ciphertext, "password1".toCharArray()) }.exceptionOrNull()

        assertTrue(error is WrongPasswordException)
    }

    @Test
    fun twoEncryptionsOfTheSameDataDifferInSaltIvAndCiphertext() {
        val a = BackupCrypto.encrypt("same".toByteArray(), "password1".toCharArray(), iterations = 1_000)
        val b = BackupCrypto.encrypt("same".toByteArray(), "password1".toCharArray(), iterations = 1_000)

        assertFalse(a.first.salt.contentEquals(b.first.salt))
        assertFalse(a.first.iv.contentEquals(b.first.iv))
        assertFalse(a.second.contentEquals(b.second))
    }

    @Test
    fun filesThatAreNotBackupsAreToldApartFromDamagedBackups() {
        assertTrue(failure("%PDF-1.7 binary".toByteArray()) is NotABackupException)
        assertTrue(failure("""{"name": "something else"}""".toByteArray()) is NotABackupException)
        assertTrue(failure("""{"format": "other.app", "formatVersion": 1}""".toByteArray()) is NotABackupException)

        val good = BackupCodec.encodePlain(BackupPayload(1, "1.2.0", sampleSnapshot())).toString(Charsets.UTF_8)
        val truncated = good.substring(0, good.length / 2).toByteArray()
        val damaged = failure(truncated)
        assertTrue(damaged is BackupFormatException && damaged !is NotABackupException)

        val missingField = good.replace("\"clientName\"", "\"client\"").toByteArray()
        assertTrue(failure(missingField).let { it is BackupFormatException && it !is NotABackupException })
    }

    @Test
    fun aNewerFormatVersionOrCipherIsRefusedNotHalfRead() {
        val newer = """{"format":"${BackupFormat.FORMAT}","formatVersion":2,"payload":{}}""".toByteArray()
        assertTrue(failure(newer) is NewerBackupException)

        val (header, ciphertext) = BackupCrypto.encrypt("{}".toByteArray(), "password1".toCharArray(), iterations = 1_000)
        val unknownCipher = BackupCodec.encodeEncrypted(header, ciphertext).toString(Charsets.UTF_8)
            .replace(BackupCrypto.CIPHER, "XCHACHA20").toByteArray()
        assertTrue(failure(unknownCipher) is NewerBackupException)
    }

    @Test
    fun unknownFieldsAreSkippedSoLaterAdditionsStillRead() {
        val payload = BackupPayload(1, "1.2.0", sampleSnapshot())
        val withExtras = BackupCodec.encodePlain(payload).toString(Charsets.UTF_8)
            .replace("\"exportedAt\"", "\"device\":{\"model\":\"x\",\"tags\":[1,2]},\"exportedAt\"")
            .replace("\"uid\":\"inv-1\"", "\"uid\":\"inv-1\",\"currency\":\"PHP\"")

        assertEquals(BackupEnvelope.Plain(payload), BackupCodec.decodeEnvelope(withExtras.toByteArray()))
    }

    @Test
    fun aValidSnapshotPassesAndEveryBrokenRuleIsCaught() {
        val good = sampleSnapshot()
        assertNull(BackupValidator.problem(good))
        assertNull(BackupValidator.problem(DatabaseSnapshot(emptyList(), emptyList(), emptyList())))

        val invoice = good.invoices.first()
        val payment = good.payments.first()
        val broken = mapOf(
            "overpaid" to good.copy(payments = good.payments + payment.copy(id = 9, uid = "p-9", requestId = "r-9", amountCentavos = 250_000)),
            "number not normalized" to good.copy(invoices = listOf(invoice.copy(invoiceNumber = "inv-001")) + good.invoices.drop(1)),
            "duplicate number" to good.copy(invoices = good.invoices + invoice.copy(id = 9, uid = "inv-9")),
            "orphan payment" to good.copy(payments = good.payments + payment.copy(id = 9, uid = "p-9", requestId = "r-9", invoiceId = 404)),
            "orphan reversal" to good.copy(reversals = good.reversals + good.reversals.first().copy(id = 9, uid = "rv-9", paymentId = 404, requestId = "x")),
            "void with active payment" to good.copy(invoices = listOf(invoice.copy(voidedAtEpochMillis = 5, voidReason = "No")) + good.invoices.drop(1)),
            "void time without reason" to good.copy(invoices = good.invoices.map { if (it.id == 2L) it.copy(voidReason = null) else it }),
            "zero payment" to good.copy(payments = listOf(payment.copy(amountCentavos = 0)) + good.payments.drop(1)),
            "unknown method" to good.copy(payments = listOf(payment.copy(method = "bitcoin")) + good.payments.drop(1)),
            "duplicate uid" to good.copy(payments = good.payments + payment.copy(id = 9, requestId = "r-9", amountCentavos = 1)),
            "reversed twice" to good.copy(reversals = good.reversals + good.reversals.first().copy(id = 9, uid = "rv-9", requestId = "rq-9")),
        )
        broken.forEach { (name, snapshot) -> assertTrue(name, BackupValidator.problem(snapshot) != null) }
    }

    private fun failure(bytes: ByteArray): Throwable? = runCatching { BackupCodec.decodeEnvelope(bytes) }.exceptionOrNull()

    /** Fictional data: an invoice paid in part (one payment reversed), and a void one. */
    private fun sampleSnapshot() = DatabaseSnapshot(
        invoices = listOf(
            InvoiceEntity(1, "inv-1", "INV-001", "Sample Studio", 250_050, 20_833, updatedAtEpochMillis = 7),
            InvoiceEntity(2, "inv-2", "INV-002", "Example Bakery \"Ñ\" ✓", Long.MAX_VALUE, -1, 0, voidedAtEpochMillis = 9, voidReason = "Duplicate"),
        ),
        payments = listOf(
            PaymentEntity(1, "p-1", 1, 100_000, 1_798_761_600_123, "r-1", method = "gcash", reference = "REF 1", note = "First"),
            PaymentEntity(2, "p-2", 1, 50, 1_798_761_600_124, "r-2"),
        ),
        reversals = listOf(PaymentReversalEntity(1, "rv-1", paymentId = 2, reversedAtEpochMillis = 1_798_761_600_200, reason = "Typo", requestId = "rq-1")),
    )
}
