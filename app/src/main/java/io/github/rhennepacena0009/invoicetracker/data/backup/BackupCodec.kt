package io.github.rhennepacena0009.invoicetracker.data.backup

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import io.github.rhennepacena0009.invoicetracker.data.local.DatabaseSnapshot
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentEntity
import io.github.rhennepacena0009.invoicetracker.data.local.PaymentReversalEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Base64

/**
 * A backup file, format version 1. UTF-8 JSON:
 *
 * ```
 * { "format": "io.github.rhennepacena0009.invoicetracker.backup",
 *   "formatVersion": 1,
 *   "encryption": null | { "cipher": "AES-256-GCM", "kdf": "PBKDF2-HMAC-SHA256",
 *                          "iterations": n, "salt": base64, "iv": base64 },
 *   "payload": { ...payload... }          // without encryption
 *            | "base64 ciphertext" }      // with encryption: the payload object, encrypted
 * ```
 *
 * The payload holds every row with its IDs: `exportedAt` (epoch millis), `appVersion`, and arrays
 * `invoices`, `payments` and `reversals`. Times are epoch milliseconds (exact); due dates are ISO
 * dates. Amounts are integer centavos. Unknown fields are skipped, so a later version 1 file that
 * adds a field still reads. A file with a higher format version is refused instead of half-read.
 */
internal object BackupFormat {
    const val FORMAT = "io.github.rhennepacena0009.invoicetracker.backup"
    const val VERSION = 1
}

/** Everything a backup restores. */
internal data class BackupPayload(
    val exportedAtMillis: Long,
    val appVersion: String,
    val snapshot: DatabaseSnapshot,
)

internal class EncryptionHeader(val iterations: Int, val salt: ByteArray, val iv: ByteArray)

/** A backup file read as far as is possible without a password. */
internal sealed interface BackupEnvelope {
    data class Plain(val payload: BackupPayload) : BackupEnvelope
    class Encrypted(val header: EncryptionHeader, val ciphertext: ByteArray) : BackupEnvelope
}

/** The file is one of ours but damaged. Never carries invoice data in its message. */
internal open class BackupFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The file isn't an Invoice Tracker backup at all. */
internal class NotABackupException(cause: Throwable? = null) : BackupFormatException("not a backup", cause)

/** The file is a backup from a newer format version, or uses a cipher this version doesn't know. */
internal class NewerBackupException : Exception("newer backup format")

internal object BackupCodec {

    fun encodePlain(payload: BackupPayload): ByteArray = writeJson { writer ->
        envelopeStart(writer)
        writer.name("encryption").nullValue()
        writer.name("payload")
        writePayload(writer, payload)
        writer.endObject()
    }

    fun encodeEncrypted(header: EncryptionHeader, ciphertext: ByteArray): ByteArray = writeJson { writer ->
        envelopeStart(writer)
        writer.name("encryption").beginObject()
        writer.name("cipher").value(BackupCrypto.CIPHER)
        writer.name("kdf").value(BackupCrypto.KDF)
        writer.name("iterations").value(header.iterations.toLong())
        writer.name("salt").value(base64(header.salt))
        writer.name("iv").value(base64(header.iv))
        writer.endObject()
        writer.name("payload").value(base64(ciphertext))
        writer.endObject()
    }

    /** The payload object alone: what gets encrypted. */
    fun encodePayload(payload: BackupPayload): ByteArray = writeJson { writePayload(it, payload) }

    fun decodeEnvelope(bytes: ByteArray): BackupEnvelope {
        // Our files name the format first; a file that fails before saying so isn't one of ours.
        var isOurs = false
        return try {
            readEnvelope(bytes) { isOurs = true }
        } catch (e: NewerBackupException) {
            throw e
        } catch (e: BackupFormatException) {
            if (isOurs) throw e else throw NotABackupException(e)
        }
    }

    private fun readEnvelope(bytes: ByteArray, onOurFormat: () -> Unit): BackupEnvelope = reading(bytes) { reader ->
        var format: String? = null
        var version: Long? = null
        var header: EncryptionHeader? = null
        var plain: BackupPayload? = null
        var ciphertext: ByteArray? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "format" -> format = reader.nextString().also { if (it == BackupFormat.FORMAT) onOurFormat() }
                "formatVersion" -> version = reader.nextLong()
                "encryption" -> header = if (reader.peek() == JsonToken.NULL) reader.nextNull().let { null } else readHeader(reader)
                // A newer version's payload may not parse here; the version check below says why.
                "payload" -> if ((version ?: 0) > BackupFormat.VERSION) reader.skipValue() else when (reader.peek()) {
                    JsonToken.BEGIN_OBJECT -> plain = readPayload(reader)
                    JsonToken.STRING -> ciphertext = unbase64(reader.nextString())
                    else -> throw BackupFormatException("payload has the wrong type")
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (format != BackupFormat.FORMAT) throw NotABackupException()
        val v = version ?: throw BackupFormatException("no format version")
        if (v > BackupFormat.VERSION) throw NewerBackupException()
        if (v < 1) throw BackupFormatException("bad format version")
        when {
            header != null && ciphertext != null && plain == null -> BackupEnvelope.Encrypted(header, ciphertext)
            header == null && plain != null && ciphertext == null -> BackupEnvelope.Plain(plain)
            else -> throw BackupFormatException("payload doesn't match encryption")
        }
    }

    fun decodePayload(bytes: ByteArray): BackupPayload = reading(bytes) { readPayload(it) }

    private fun envelopeStart(writer: JsonWriter) {
        writer.beginObject()
        writer.name("format").value(BackupFormat.FORMAT)
        writer.name("formatVersion").value(BackupFormat.VERSION.toLong())
    }

    private fun writePayload(writer: JsonWriter, payload: BackupPayload) {
        writer.beginObject()
        writer.name("exportedAt").value(payload.exportedAtMillis)
        writer.name("appVersion").value(payload.appVersion)
        writer.name("invoices").beginArray()
        payload.snapshot.invoices.forEach { invoice ->
            writer.beginObject()
            writer.name("id").value(invoice.id)
            writer.name("uid").value(invoice.uid)
            writer.name("invoiceNumber").value(invoice.invoiceNumber)
            writer.name("clientName").value(invoice.clientName)
            writer.name("amountCentavos").value(invoice.amountCentavos)
            writer.name("dueDate").value(LocalDate.ofEpochDay(invoice.dueDateEpochDay).toString())
            writer.name("updatedAt").value(invoice.updatedAtEpochMillis)
            writer.name("voidedAt").nullableValue(invoice.voidedAtEpochMillis)
            writer.name("voidReason").value(invoice.voidReason)
            writer.endObject()
        }
        writer.endArray()
        writer.name("payments").beginArray()
        payload.snapshot.payments.forEach { payment ->
            writer.beginObject()
            writer.name("id").value(payment.id)
            writer.name("uid").value(payment.uid)
            writer.name("invoiceId").value(payment.invoiceId)
            writer.name("amountCentavos").value(payment.amountCentavos)
            writer.name("recordedAt").value(payment.recordedAtEpochMillis)
            writer.name("requestId").value(payment.requestId)
            writer.name("method").value(payment.method)
            writer.name("reference").value(payment.reference)
            writer.name("note").value(payment.note)
            writer.endObject()
        }
        writer.endArray()
        writer.name("reversals").beginArray()
        payload.snapshot.reversals.forEach { reversal ->
            writer.beginObject()
            writer.name("id").value(reversal.id)
            writer.name("uid").value(reversal.uid)
            writer.name("paymentId").value(reversal.paymentId)
            writer.name("reversedAt").value(reversal.reversedAtEpochMillis)
            writer.name("reason").value(reversal.reason)
            writer.name("requestId").value(reversal.requestId)
            writer.endObject()
        }
        writer.endArray()
        writer.endObject()
    }

    private fun readHeader(reader: JsonReader): EncryptionHeader {
        var cipher: String? = null
        var kdf: String? = null
        var iterations: Long? = null
        var salt: ByteArray? = null
        var iv: ByteArray? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "cipher" -> cipher = reader.nextString()
                "kdf" -> kdf = reader.nextString()
                "iterations" -> iterations = reader.nextLong()
                "salt" -> salt = unbase64(reader.nextString())
                "iv" -> iv = unbase64(reader.nextString())
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (cipher != BackupCrypto.CIPHER || kdf != BackupCrypto.KDF) throw NewerBackupException()
        val rounds = iterations ?: throw BackupFormatException("no iterations")
        if (rounds !in 1..BackupCrypto.MAX_ITERATIONS) throw BackupFormatException("iterations out of range")
        return EncryptionHeader(
            iterations = rounds.toInt(),
            salt = salt?.takeIf { it.size >= 16 } ?: throw BackupFormatException("bad salt"),
            iv = iv?.takeIf { it.size == BackupCrypto.IV_BYTES } ?: throw BackupFormatException("bad iv"),
        )
    }

    private fun readPayload(reader: JsonReader): BackupPayload {
        var exportedAt: Long? = null
        var appVersion: String? = null
        var invoices: List<InvoiceEntity>? = null
        var payments: List<PaymentEntity>? = null
        var reversals: List<PaymentReversalEntity>? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "exportedAt" -> exportedAt = reader.nextLong()
                "appVersion" -> appVersion = reader.nextString()
                "invoices" -> invoices = reader.readArray(::readInvoice)
                "payments" -> payments = reader.readArray(::readPayment)
                "reversals" -> reversals = reader.readArray(::readReversal)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return BackupPayload(
            exportedAtMillis = exportedAt.required("exportedAt"),
            appVersion = appVersion.required("appVersion"),
            snapshot = DatabaseSnapshot(
                invoices = invoices.required("invoices"),
                payments = payments.required("payments"),
                reversals = reversals.required("reversals"),
            ),
        )
    }

    private fun readInvoice(reader: JsonReader): InvoiceEntity {
        val fields = reader.readFields()
        return InvoiceEntity(
            id = fields.long("id"),
            uid = fields.string("uid"),
            invoiceNumber = fields.string("invoiceNumber"),
            clientName = fields.string("clientName"),
            amountCentavos = fields.long("amountCentavos"),
            dueDateEpochDay = try {
                LocalDate.parse(fields.string("dueDate")).toEpochDay()
            } catch (e: DateTimeException) {
                throw BackupFormatException("bad due date", e)
            },
            updatedAtEpochMillis = fields.long("updatedAt"),
            voidedAtEpochMillis = fields.longOrNull("voidedAt"),
            voidReason = fields.stringOrNull("voidReason"),
        )
    }

    private fun readPayment(reader: JsonReader): PaymentEntity {
        val fields = reader.readFields()
        return PaymentEntity(
            id = fields.long("id"),
            uid = fields.string("uid"),
            invoiceId = fields.long("invoiceId"),
            amountCentavos = fields.long("amountCentavos"),
            recordedAtEpochMillis = fields.long("recordedAt"),
            requestId = fields.string("requestId"),
            method = fields.stringOrNull("method"),
            reference = fields.stringOrNull("reference"),
            note = fields.stringOrNull("note"),
        )
    }

    private fun readReversal(reader: JsonReader): PaymentReversalEntity {
        val fields = reader.readFields()
        return PaymentReversalEntity(
            id = fields.long("id"),
            uid = fields.string("uid"),
            paymentId = fields.long("paymentId"),
            reversedAtEpochMillis = fields.long("reversedAt"),
            reason = fields.string("reason"),
            requestId = fields.string("requestId"),
        )
    }

    private fun <T> JsonReader.readArray(readItem: (JsonReader) -> T): List<T> {
        val items = ArrayList<T>()
        beginArray()
        while (hasNext()) items += readItem(this)
        endArray()
        return items
    }

    /** One flat object of strings, whole numbers and nulls. Anything else in it is skipped. */
    private fun JsonReader.readFields(): Map<String, Any?> {
        val fields = HashMap<String, Any?>()
        beginObject()
        while (hasNext()) {
            val name = nextName()
            when (peek()) {
                JsonToken.NULL -> { nextNull(); fields[name] = null }
                JsonToken.STRING -> fields[name] = nextString()
                JsonToken.NUMBER -> fields[name] = nextLong()
                else -> skipValue()
            }
        }
        endObject()
        return fields
    }

    private fun Map<String, Any?>.long(name: String): Long = this[name] as? Long ?: throw BackupFormatException("missing $name")
    private fun Map<String, Any?>.longOrNull(name: String): Long? =
        if (this[name] == null) null else long(name)
    private fun Map<String, Any?>.string(name: String): String = this[name] as? String ?: throw BackupFormatException("missing $name")
    private fun Map<String, Any?>.stringOrNull(name: String): String? =
        if (this[name] == null) null else string(name)

    private fun <T> T?.required(name: String): T = this ?: throw BackupFormatException("missing $name")

    private fun JsonWriter.nullableValue(value: Long?): JsonWriter = if (value == null) nullValue() else value(value)

    private fun writeJson(write: (JsonWriter) -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        JsonWriter(OutputStreamWriter(bytes, Charsets.UTF_8)).use { writer -> write(writer) }
        return bytes.toByteArray()
    }

    /** Every way a malformed file can fail to parse becomes a [BackupFormatException]. */
    private fun <T> reading(bytes: ByteArray, read: (JsonReader) -> T): T =
        try {
            JsonReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)).use { reader ->
                read(reader).also {
                    if (reader.peek() != JsonToken.END_DOCUMENT) throw BackupFormatException("trailing data")
                }
            }
        } catch (e: BackupFormatException) {
            throw e
        } catch (e: NewerBackupException) {
            throw e
        } catch (e: IOException) {
            throw BackupFormatException("malformed JSON", e)
        } catch (e: IllegalStateException) {
            throw BackupFormatException("unexpected JSON structure", e)
        } catch (e: NumberFormatException) {
            throw BackupFormatException("bad number", e)
        } catch (e: IllegalArgumentException) {
            throw BackupFormatException("bad base64", e)
        }

    private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun unbase64(text: String): ByteArray = Base64.getDecoder().decode(text)
}
