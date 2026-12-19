package io.github.rhennepacena0009.invoicetracker.model

import java.util.Locale

/** The single normalization policy for invoice numbers, used on both create and edit. */
object InvoiceNumber {
    /**
     * Trims surrounding whitespace and upper-cases with the root locale, so "inv-001 " and "INV-001"
     * are the same number on every device (a Turkish locale, for example, would otherwise change "i").
     */
    fun normalize(raw: String): String = raw.trim().uppercase(Locale.ROOT)
}
