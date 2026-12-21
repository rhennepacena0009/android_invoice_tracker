package io.github.rhennepacena0009.invoicetracker.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.repository.MarkPaidResult
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class RoomInvoiceRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = MutableClock(Instant.parse("2026-12-19T03:00:00Z"))
    private lateinit var db: InvoiceDatabase
    private lateinit var repository: RoomInvoiceRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, InvoiceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomInvoiceRepository(db.invoiceDao(), clock)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun createStoresANormalizedUnpaidInvoice() = runTest {
        val result = repository.create(input(number = "  inv-001 ", client = "  Sample Studio "))

        val id = (result as SaveResult.Saved).id
        val stored = repository.getInvoice(id)!!
        assertEquals("INV-001", stored.invoiceNumber)
        assertEquals("Sample Studio", stored.clientName)
        assertEquals(250_050L, stored.amountCentavos)
        assertEquals(LocalDate.of(2027, 1, 15), stored.dueDate)
        assertNull(stored.paidAt)
    }

    @Test
    fun createWithAnEquivalentNormalizedNumberIsADuplicateAndChangesNothing() = runTest {
        val first = repository.create(input(number = "INV-001", client = "Sample Studio")) as SaveResult.Saved

        val second = repository.create(input(number = " inv-001", client = "Other Client"))

        assertEquals(SaveResult.DuplicateNumber, second)
        assertEquals(1, repository.observeInvoices().first().size)
        assertEquals("Sample Studio", repository.getInvoice(first.id)!!.clientName)
    }

    @Test
    fun editingToAnotherInvoicesNumberIsADuplicateAndLeavesBothUnchanged() = runTest {
        repository.create(input(number = "INV-001"))
        val second = repository.create(input(number = "INV-002", client = "Second")) as SaveResult.Saved

        val result = repository.update(second.id, input(number = "inv-001", client = "Renamed"))

        assertEquals(SaveResult.DuplicateNumber, result)
        val stored = repository.getInvoice(second.id)!!
        assertEquals("INV-002", stored.invoiceNumber)
        assertEquals("Second", stored.clientName)
    }

    @Test
    fun editingKeepsItsOwnNumberWithoutCountingAsADuplicate() = runTest {
        val saved = repository.create(input(number = "INV-001")) as SaveResult.Saved

        val result = repository.update(saved.id, input(number = "inv-001", amount = 275_000))

        assertEquals(SaveResult.Saved(saved.id), result)
        assertEquals(275_000L, repository.getInvoice(saved.id)!!.amountCentavos)
    }

    @Test
    fun updatingAMissingInvoiceReportsNotFound() = runTest {
        assertEquals(SaveResult.NotFound, repository.update(99, input()))
    }

    @Test
    fun markPaidRecordsOnceAndARepeatKeepsTheOriginalTime() = runTest {
        val id = (repository.create(input()) as SaveResult.Saved).id
        val firstPaymentTime = clock.instant()

        assertEquals(MarkPaidResult.Recorded, repository.markPaid(id))
        clock.instant = firstPaymentTime.plusSeconds(3_600)
        assertEquals(MarkPaidResult.AlreadyPaid, repository.markPaid(id))

        assertEquals(firstPaymentTime, repository.getInvoice(id)!!.paidAt)
    }

    @Test
    fun markPaidOnAMissingInvoiceReportsNotFound() = runTest {
        assertEquals(MarkPaidResult.NotFound, repository.markPaid(404))
    }

    @Test
    fun savingADraftOpenedBeforePaymentIsRejectedAndChangesNothing() = runTest {
        val id = (repository.create(input(amount = 250_000)) as SaveResult.Saved).id
        val draft = repository.getInvoice(id)!! // editor opens with the unpaid record
        val paymentTime = clock.instant()
        repository.markPaid(id) // payment recorded while the draft is open
        clock.instant = paymentTime.plusSeconds(3_600)

        val result = repository.update(id, input(number = draft.invoiceNumber, amount = 275_000))

        assertEquals(SaveResult.AlreadyPaid, result)
        assertEquals(draft.copy(paidAt = paymentTime), repository.getInvoice(id))
    }

    @Test
    fun editingAPaidInvoiceToATakenNumberReportsAlreadyPaidNotDuplicate() = runTest {
        repository.create(input(number = "INV-001"))
        val paid = repository.create(input(number = "INV-002")) as SaveResult.Saved
        repository.markPaid(paid.id)

        assertEquals(SaveResult.AlreadyPaid, repository.update(paid.id, input(number = "INV-001")))
        assertEquals("INV-002", repository.getInvoice(paid.id)!!.invoiceNumber)
    }

    @Test
    fun invoicesSurviveClosingAndReopeningTheDatabaseFile() = runTest {
        val name = "persistence-test.db"
        context.deleteDatabase(name)
        val firstOpen = Room.databaseBuilder(context, InvoiceDatabase::class.java, name).build()
        val id = (RoomInvoiceRepository(firstOpen.invoiceDao(), clock).create(input(amount = 275_000)) as SaveResult.Saved).id
        RoomInvoiceRepository(firstOpen.invoiceDao(), clock).markPaid(id)
        firstOpen.close()

        val reopened = Room.databaseBuilder(context, InvoiceDatabase::class.java, name).build()
        val stored = RoomInvoiceRepository(reopened.invoiceDao(), clock).getInvoice(id)!!
        reopened.close()
        context.deleteDatabase(name)

        assertEquals(275_000L, stored.amountCentavos)
        assertTrue(stored.isPaid)
    }

    private fun input(
        number: String = "INV-001",
        client: String = "Sample Studio",
        amount: Long = 250_050,
        dueDate: LocalDate = LocalDate.of(2027, 1, 15),
    ) = InvoiceInput(number, client, amount, dueDate)
}

/** A clock tests can move forward. */
class MutableClock(var instant: Instant) : Clock() {
    override fun instant(): Instant = instant
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
}
