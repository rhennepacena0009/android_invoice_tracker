package io.github.rhennepacena0009.invoicetracker.sampledata

import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SampleInvoicesTest {

    private val now = Instant.parse("2026-12-19T03:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.ofHours(8))
    private val rows = SampleInvoices.generate(clock)

    @Test
    fun `generates a thousand rows with unique, already-normalized numbers`() {
        assertEquals(1_000, rows.size)
        assertEquals(1_000, rows.map { it.invoiceNumber }.toSet().size)
        // The generator writes entities directly, so it must store numbers as the repository would.
        assertTrue(rows.all { InvoiceNumber.normalize(it.invoiceNumber) == it.invoiceNumber })
    }

    @Test
    fun `values are positive amounts, include both statuses, and no payment is in the future`() {
        assertTrue(rows.all { it.amountCentavos in 50_000..15_000_000 })
        assertTrue(rows.all { it.clientName.isNotBlank() && it.clientName == it.clientName.trim() })
        assertTrue(rows.any { it.paidAtEpochMillis == null })
        assertTrue(rows.any { it.paidAtEpochMillis != null })
        assertTrue(rows.mapNotNull { it.paidAtEpochMillis }.all { it < now.toEpochMilli() })
    }

    @Test
    fun `the same day produces the same rows`() {
        assertEquals(rows, SampleInvoices.generate(clock))
    }
}
