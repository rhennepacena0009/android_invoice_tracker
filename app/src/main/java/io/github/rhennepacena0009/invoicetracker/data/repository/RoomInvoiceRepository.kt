package io.github.rhennepacena0009.invoicetracker.data.repository

import android.database.sqlite.SQLiteConstraintException
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDao
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceListRow
import io.github.rhennepacena0009.invoicetracker.model.Invoice
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import io.github.rhennepacena0009.invoicetracker.model.InvoiceSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

class RoomInvoiceRepository(
    private val dao: InvoiceDao,
    private val clock: Clock,
) : InvoiceRepository {

    override fun observeInvoices(): Flow<List<InvoiceSummary>> =
        dao.observeList().map { rows -> rows.map { it.toSummary() } }

    override fun observeInvoice(id: Long): Flow<Invoice?> =
        dao.observeById(id).map { it?.toModel() }

    override suspend fun getInvoice(id: Long): Invoice? = dao.getById(id)?.toModel()

    override suspend fun create(input: InvoiceInput): SaveResult = duplicateAsResult {
        val id = dao.insert(
            InvoiceEntity(
                invoiceNumber = InvoiceNumber.normalize(input.invoiceNumber),
                clientName = input.clientName.trim(),
                amountCentavos = input.amountCentavos,
                dueDateEpochDay = input.dueDate.toEpochDay(),
            ),
        )
        SaveResult.Saved(id)
    }

    override suspend fun update(id: Long, input: InvoiceInput): SaveResult = duplicateAsResult {
        val changed = dao.updateDetails(
            id = id,
            invoiceNumber = InvoiceNumber.normalize(input.invoiceNumber),
            clientName = input.clientName.trim(),
            amountCentavos = input.amountCentavos,
            dueDateEpochDay = input.dueDate.toEpochDay(),
        )
        when {
            changed == 1 -> SaveResult.Saved(id)
            // Nothing changed: find out why instead of guessing.
            dao.getById(id) == null -> SaveResult.NotFound
            else -> SaveResult.AlreadyPaid
        }
    }

    override suspend fun markPaid(id: Long): MarkPaidResult {
        if (dao.markPaid(id, clock.millis()) == 1) return MarkPaidResult.Recorded
        // Nothing changed: find out why instead of guessing.
        return if (dao.getById(id) == null) MarkPaidResult.NotFound else MarkPaidResult.AlreadyPaid
    }

    /** Maps only the invoice-number uniqueness violation to a result; any other failure is rethrown. */
    private inline fun duplicateAsResult(write: () -> SaveResult): SaveResult =
        try {
            write()
        } catch (e: SQLiteConstraintException) {
            if (e.isInvoiceNumberConflict()) SaveResult.DuplicateNumber else throw e
        }

    private fun SQLiteConstraintException.isInvoiceNumberConflict(): Boolean =
        message.orEmpty().let { it.contains("UNIQUE", ignoreCase = true) && it.contains("invoices.invoiceNumber") }
}

private fun InvoiceListRow.toSummary() = InvoiceSummary(
    id = id,
    invoiceNumber = invoiceNumber,
    clientName = clientName,
    amountCentavos = amountCentavos,
    dueDate = LocalDate.ofEpochDay(dueDateEpochDay),
    isPaid = isPaid,
)

private fun InvoiceEntity.toModel() = Invoice(
    id = id,
    invoiceNumber = invoiceNumber,
    clientName = clientName,
    amountCentavos = amountCentavos,
    dueDate = LocalDate.ofEpochDay(dueDateEpochDay),
    paidAt = paidAtEpochMillis?.let(Instant::ofEpochMilli),
)
