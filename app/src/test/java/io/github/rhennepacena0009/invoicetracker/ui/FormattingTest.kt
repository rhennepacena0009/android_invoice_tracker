package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.ui.format.formatDate
import io.github.rhennepacena0009.invoicetracker.ui.format.formatPesos
import io.github.rhennepacena0009.invoicetracker.ui.format.paidOnDate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class FormattingTest {

    @Test
    fun `centavos format as Philippine pesos`() {
        assertEquals("₱2,500.00", formatPesos(250_000))
        assertEquals("₱2,750.50", formatPesos(275_050))
        assertEquals("₱0.01", formatPesos(1))
    }

    @Test
    fun `large amounts keep every centavo`() {
        assertEquals("₱92,233,720,368,547,758.07", formatPesos(Long.MAX_VALUE))
    }

    @Test
    fun `dates follow the given locale`() {
        assertEquals("Jan 15, 2027", formatDate(LocalDate.of(2027, 1, 15), Locale.US))
    }

    @Test
    fun `the paid date is the calendar day where the user is`() {
        // 23:30 UTC on Jan 9 is already Jan 10 in Manila (UTC+8).
        val paidAt = Instant.parse("2027-01-09T23:30:00Z")

        assertEquals(LocalDate.of(2027, 1, 10), paidOnDate(paidAt, ZoneId.of("Asia/Manila")))
        assertEquals(LocalDate.of(2027, 1, 9), paidOnDate(paidAt, ZoneId.of("UTC")))
    }
}
