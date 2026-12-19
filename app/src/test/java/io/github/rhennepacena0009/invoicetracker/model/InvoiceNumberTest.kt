package io.github.rhennepacena0009.invoicetracker.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class InvoiceNumberTest {

    @Test
    fun `equivalent numbers normalize to the same value`() {
        assertEquals("INV-001", InvoiceNumber.normalize("INV-001"))
        assertEquals("INV-001", InvoiceNumber.normalize("  inv-001  "))
        assertEquals("INV-001", InvoiceNumber.normalize("Inv-001\t"))
    }

    @Test
    fun `normalization does not depend on the device locale`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR")) // Turkish upper-cases "i" to dotted "İ"
            assertEquals("INV-001", InvoiceNumber.normalize("inv-001"))
        } finally {
            Locale.setDefault(original)
        }
    }
}
