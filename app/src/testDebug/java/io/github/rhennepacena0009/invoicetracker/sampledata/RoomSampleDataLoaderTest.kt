package io.github.rhennepacena0009.invoicetracker.sampledata

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.model.InvoiceInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class RoomSampleDataLoaderTest {

    private val clock = Clock.fixed(Instant.parse("2026-12-19T03:00:00Z"), ZoneOffset.UTC)
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        InvoiceDatabase::class.java,
    ).build()
    private val repository = RoomInvoiceRepository(db.invoiceDao(), clock)
    private val loader = RoomSampleDataLoader({ db }, clock)

    @After
    fun tearDown() = db.close()

    @Test
    fun `adds every row once, keeps existing invoices, and a second run adds nothing`() = runTest {
        repository.create(InvoiceInput("INV-001", "Sample Studio", 250_000, LocalDate.of(2027, 1, 15)))

        assertEquals(SampleDataResult.Added(1_000), loader.addSampleInvoices())
        val rows = repository.observeInvoices(YearMonth.of(2026, 12)).first()
        assertEquals(1_001, rows.size)
        // Every generated payment went through the checked path: none was refused or trimmed.
        val expected = SampleInvoices.generate(clock).sumOf { row -> row.payments.sumOf { it.amountCentavos } }
        assertEquals(expected, rows.sumOf { it.paidCentavos })

        assertEquals(SampleDataResult.AlreadyAdded, loader.addSampleInvoices())
        assertEquals(1_001, repository.observeInvoices(YearMonth.of(2026, 12)).first().size)
    }
}
