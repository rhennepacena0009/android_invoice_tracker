package io.github.rhennepacena0009.invoicetracker.model

import java.util.Locale

/** The single normalization policy for invoice numbers, used on both create and edit. */
object InvoiceNumber {
    /** The longest number the form accepts, counted after [normalize], as it would be stored. */
    const val MaxLength = 30

    /**
     * Trims surrounding whitespace and upper-cases with the root locale, so "inv-001 " and "INV-001"
     * are the same number on every device (a Turkish locale, for example, would otherwise change "i").
     */
    fun normalize(raw: String): String = raw.trim().uppercase(Locale.ROOT)
}
