package io.github.rhennepacena0009.invoicetracker.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDao
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InvoiceDaoTest {

    private lateinit var db: InvoiceDatabase
    private lateinit var dao: InvoiceDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, InvoiceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.invoiceDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun insertWithAnExistingInvoiceNumberFailsAndLeavesTheFirstInvoiceUntouched() = runTest {
        val firstId = dao.insert(invoice(number = "INV-001", client = "Sample Studio", amount = 250_000))

        val error = try {
            dao.insert(invoice(number = "INV-001", client = "Other", amount = 1))
            null
        } catch (e: SQLiteConstraintException) {
            e
        }

        assertNotNull("second insert must be rejected", error)

        val stored = dao.getById(firstId)!!
        assertEquals("Sample Studio", stored.clientName)
        assertEquals(250_000L, stored.amountCentavos)
        assertEquals(1, dao.observeList().first().size)
    }

    @Test
    fun markPaidTwiceKeepsTheFirstTimestamp() = runTest {
        val id = dao.insert(invoice())

        assertEquals(1, dao.markPaid(id, nowMillis = 1_000))
        assertEquals(0, dao.markPaid(id, nowMillis = 2_000))

        assertEquals(1_000L, dao.getById(id)!!.paidAtEpochMillis)
    }

    @Test
    fun updatingAnUnpaidInvoiceChangesItsDetails() = runTest {
        val id = dao.insert(invoice(amount = 250_000))

        assertEquals(1, dao.updateDetails(id, "INV-001", "Sample Studio", 275_000, dueDateEpochDay = 20_500))

        val stored = dao.getById(id)!!
        assertEquals(275_000L, stored.amountCentavos)
        assertEquals(20_500L, stored.dueDateEpochDay)
        assertNull(stored.paidAtEpochMillis)
    }

    @Test
    fun updatingAPaidInvoiceChangesNothing() = runTest {
        val id = dao.insert(invoice(amount = 250_000))
        dao.markPaid(id, nowMillis = 1_000)
        val paid = dao.getById(id)!!

        val changed = dao.updateDetails(id, "INV-002", "Other", 275_000, dueDateEpochDay = 20_500)

        assertEquals(0, changed)
        assertEquals(paid, dao.getById(id))
        assertEquals(250_000L, paid.amountCentavos)
        assertEquals(1_000L, paid.paidAtEpochMillis)
    }

    @Test
    fun updatingAMissingInvoiceChangesNoRows() = runTest {
        assertEquals(0, dao.updateDetails(42, "INV-042", "Nobody", 100, 20_000))
    }

    @Test
    fun listIsOrderedByDueDateThenIdAndReportsPaidState() = runTest {
        val late = dao.insert(invoice(number = "INV-003", dueDateEpochDay = 20_010))
        val earlyA = dao.insert(invoice(number = "INV-001", dueDateEpochDay = 20_000))
        val earlyB = dao.insert(invoice(number = "INV-002", dueDateEpochDay = 20_000))
        dao.markPaid(earlyB, nowMillis = 5)

        val rows = dao.observeList().first()

        assertEquals(listOf(earlyA, earlyB, late), rows.map { it.id })
        assertEquals(listOf(false, true, false), rows.map { it.isPaid })
    }

    private fun invoice(
        number: String = "INV-001",
        client: String = "Sample Studio",
        amount: Long = 250_000,
        dueDateEpochDay: Long = 20_000,
    ) = InvoiceEntity(
        invoiceNumber = number,
        clientName = client,
        amountCentavos = amount,
        dueDateEpochDay = dueDateEpochDay,
    )
}
