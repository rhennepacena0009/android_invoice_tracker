package io.github.rhennepacena0009.invoicetracker.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.repository.PaymentResult
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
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
        assertTrue(stored.payments.isEmpty())
    }

    @Test
    fun createWithAnEquivalentNormalizedNumberIsADuplicateAndChangesNothing() = runTest {
        val first = repository.create(input(number = "INV-001", client = "Sample Studio")) as SaveResult.Saved

        val second = repository.create(input(number = " inv-001", client = "Other Client"))

        assertEquals(SaveResult.DuplicateNumber, second)
        assertEquals(1, repository.observeInvoices(YearMonth.of(2026, 12)).first().size)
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

        assertEquals(PaymentResult.Recorded(1, 250_050), repository.markPaid(id))
        clock.instant = firstPaymentTime.plusSeconds(3_600)
        assertEquals(PaymentResult.AlreadyPaid, repository.markPaid(id))

        val stored = repository.getInvoice(id)!!
        assertEquals(firstPaymentTime, stored.paidAt)
        assertEquals(1, stored.payments.size)
    }

    @Test
    fun markPaidOnAMissingInvoiceReportsNotFound() = runTest {
        assertEquals(PaymentResult.NotFound, repository.markPaid(404))
        assertEquals(PaymentResult.NotFound, repository.recordPayment(404, 100))
    }

    @Test
    fun partialPaymentsAddUpExactlyAndMarkPaidSettlesTheRestToTheCentavo() = runTest {
        val id = (repository.create(input(amount = 100_000)) as SaveResult.Saved).id

        // Three equal thirds of ₱1,000.00 can't be exact; the last centavo goes to Mark Paid.
        repeat(3) { repository.recordPayment(id, 33_333) }
        val partly = repository.getInvoice(id)!!
        assertEquals(99_999L, partly.paidCentavos)
        assertEquals(1L, partly.balanceCentavos)
        assertEquals(false, partly.isPaid)

        assertEquals(PaymentResult.Recorded(4, 1), repository.markPaid(id))
        val paid = repository.getInvoice(id)!!
        assertEquals(listOf(33_333L, 33_333L, 33_333L, 1L), paid.payments.map { it.amountCentavos })
        assertEquals(0L, paid.balanceCentavos)
        assertTrue(paid.isPaid)
    }

    @Test
    fun overpaymentsAndNonPositiveAmountsAreRejectedAndWriteNothing() = runTest {
        val id = (repository.create(input(amount = 10_000)) as SaveResult.Saved).id
        repository.recordPayment(id, 4_000)

        assertEquals(PaymentResult.ExceedsBalance(6_000), repository.recordPayment(id, 6_001))
        assertEquals(PaymentResult.InvalidAmount, repository.recordPayment(id, 0))
        assertEquals(PaymentResult.InvalidAmount, repository.recordPayment(id, -1))
        assertEquals(PaymentResult.InvalidAmount, repository.recordPayment(id, Long.MIN_VALUE))

        assertEquals(listOf(4_000L), repository.getInvoice(id)!!.payments.map { it.amountCentavos })
    }

    @Test
    fun aDuplicateSubmissionIsRecordedOnce() = runTest {
        val id = (repository.create(input(amount = 10_000)) as SaveResult.Saved).id

        val first = repository.recordPayment(id, 3_000, requestId = "dialog-1")
        val again = repository.recordPayment(id, 3_000, requestId = "dialog-1")
        val markPaidTwice = listOf(repository.markPaid(id, requestId = "dialog-2"), repository.markPaid(id, requestId = "dialog-2"))

        assertEquals(PaymentResult.Recorded(1, 3_000), first)
        assertEquals(PaymentResult.Recorded(1, 3_000, repeated = true), again)
        assertEquals(listOf(PaymentResult.Recorded(2, 7_000), PaymentResult.Recorded(2, 7_000, repeated = true)), markPaidTwice)
        assertEquals(listOf(3_000L, 7_000L), repository.getInvoice(id)!!.payments.map { it.amountCentavos })
    }

    @Test
    fun competingWritersNeverOverpay() = runTest {
        val id = (repository.create(input(amount = 10_000)) as SaveResult.Saved).id

        // Twenty writers race for a balance that fits only some of them; each alone would fit.
        val results = withContext(Dispatchers.IO) {
            (1..20).map { n ->
                async { if (n % 2 == 0) repository.markPaid(id) else repository.recordPayment(id, 3_000) }
            }.awaitAll()
        }

        val stored = repository.getInvoice(id)!!
        assertEquals(10_000L, stored.paidCentavos)
        assertEquals(stored.payments.size, results.count { it is PaymentResult.Recorded })
        assertTrue(results.all { it is PaymentResult.Recorded || it is PaymentResult.AlreadyPaid || it is PaymentResult.ExceedsBalance })
    }

    @Test
    fun savingADraftOpenedBeforeAnyPaymentIsRejectedAndChangesNothing() = runTest {
        val id = (repository.create(input(amount = 250_000)) as SaveResult.Saved).id
        val draft = repository.getInvoice(id)!! // editor opens with no payments
        repository.recordPayment(id, 1_000) // a partial payment is recorded while the draft is open
        val afterPayment = repository.getInvoice(id)!!

        val result = repository.update(id, input(number = draft.invoiceNumber, amount = 275_000))

        assertEquals(SaveResult.Locked, result)
        assertEquals(afterPayment, repository.getInvoice(id))
        assertEquals(250_000L, afterPayment.amountCentavos)
    }

    @Test
    fun editingAPaidInvoiceToATakenNumberReportsLockedNotDuplicate() = runTest {
        repository.create(input(number = "INV-001"))
        val paid = repository.create(input(number = "INV-002")) as SaveResult.Saved
        repository.markPaid(paid.id)

        assertEquals(SaveResult.Locked, repository.update(paid.id, input(number = "INV-001")))
        assertEquals("INV-002", repository.getInvoice(paid.id)!!.invoiceNumber)
    }

    @Test
    fun collectedThisMonthFollowsTheCalendarMonthInTheDevicesTimeZone() = runTest {
        val manila = ZoneId.of("Asia/Manila") // UTC+8
        val local = RoomInvoiceRepository(db.invoiceDao(), clock) { manila }
        val id = (local.create(input(amount = 100_000)) as SaveResult.Saved).id
        clock.instant = Instant.parse("2026-11-30T15:59:59.999Z") // Nov 30, 23:59:59.999 in Manila
        local.recordPayment(id, 1_000)
        clock.instant = Instant.parse("2026-11-30T16:00:00Z") // Dec 1, 00:00 in Manila
        local.recordPayment(id, 2_000)

        val december = local.observeInvoices(YearMonth.of(2026, 12)).first().single()
        val november = local.observeInvoices(YearMonth.of(2026, 11)).first().single()

        assertEquals(3_000L, december.paidCentavos)
        assertEquals(2_000L, december.collectedInMonthCentavos)
        assertEquals(1_000L, november.collectedInMonthCentavos)
    }

    @Test
    fun invoicesSurviveClosingAndReopeningTheDatabaseFile() = runTest {
        val name = "persistence-test.db"
        context.deleteDatabase(name)
        val firstOpen = Room.databaseBuilder(context, InvoiceDatabase::class.java, name).addMigrations(*InvoiceDatabase.MIGRATIONS).build()
        val id = (RoomInvoiceRepository(firstOpen.invoiceDao(), clock).create(input(amount = 275_000)) as SaveResult.Saved).id
        RoomInvoiceRepository(firstOpen.invoiceDao(), clock).recordPayment(id, 100_000)
        firstOpen.close()

        val reopened = Room.databaseBuilder(context, InvoiceDatabase::class.java, name).addMigrations(*InvoiceDatabase.MIGRATIONS).build()
        val stored = RoomInvoiceRepository(reopened.invoiceDao(), clock).getInvoice(id)!!
        reopened.close()
        context.deleteDatabase(name)

        assertEquals(275_000L, stored.amountCentavos)
        assertEquals(listOf(100_000L), stored.payments.map { it.amountCentavos })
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
