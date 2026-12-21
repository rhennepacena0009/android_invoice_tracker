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
        assertEquals(1_000, rows.map { it.invoice.invoiceNumber }.toSet().size)
        // The generator writes entities directly, so it must store numbers as the repository would.
        assertTrue(rows.all { InvoiceNumber.normalize(it.invoice.invoiceNumber) == it.invoice.invoiceNumber })
    }

    @Test
    fun `amounts are positive, payments never exceed them, every status appears, and no payment is in the future`() {
        assertTrue(rows.all { it.invoice.amountCentavos in 50_000..15_000_000 })
        assertTrue(rows.all { it.invoice.clientName.isNotBlank() && it.invoice.clientName == it.invoice.clientName.trim() })
        val payments = rows.flatMap { it.payments }
        assertTrue(payments.all { it.amountCentavos > 0 && it.recordedAtEpochMillis < now.toEpochMilli() })
        val paid = rows.map { row -> row.payments.sumOf { it.amountCentavos } to row.invoice.amountCentavos }
        assertTrue(paid.all { (sum, amount) -> sum <= amount })
        assertTrue(paid.any { (sum, _) -> sum == 0L }) // unpaid
        assertTrue(paid.any { (sum, amount) -> sum in 1 until amount }) // partly paid
        assertTrue(paid.any { (sum, amount) -> sum == amount }) // paid
    }

    @Test
    fun `the same day produces the same rows`() {
        assertEquals(rows, SampleInvoices.generate(clock))
    }
}
