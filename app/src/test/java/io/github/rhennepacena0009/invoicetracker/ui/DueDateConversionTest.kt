package io.github.rhennepacena0009.invoicetracker.ui

import io.github.rhennepacena0009.invoicetracker.ui.editor.pickerMillisToDate
import io.github.rhennepacena0009.invoicetracker.ui.editor.toPickerMillis
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

class DueDateConversionTest {

    @Test
    fun `the picked calendar date is kept in every device time zone`() {
        val original = TimeZone.getDefault()
        try {
            // West of UTC is where a naive local-zone conversion would land on the previous day.
            listOf("America/Los_Angeles", "Asia/Manila", "Pacific/Kiritimati", "Pacific/Pago_Pago").forEach { zone ->
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val date = LocalDate.of(2027, 1, 15)
                assertEquals("zone $zone", date, pickerMillisToDate(date.toPickerMillis()))
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `picker millis are UTC midnight`() {
        // 1_799_971_200_000 ms is 2027-01-15T00:00:00Z.
        assertEquals(1_799_971_200_000L, LocalDate.of(2027, 1, 15).toPickerMillis())
        assertEquals(LocalDate.of(2027, 1, 15), pickerMillisToDate(1_799_971_200_000L))
        // Any time during that UTC day is still that date.
        assertEquals(LocalDate.of(2027, 1, 15), pickerMillisToDate(1_799_971_200_000L + 86_399_999L))
    }
}
