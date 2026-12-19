package io.github.rhennepacena0009.invoicetracker.model

import java.math.BigDecimal

sealed interface AmountParseResult {
    data class Valid(val centavos: Long) : AmountParseResult
    data object Blank : AmountParseResult
    data object InvalidFormat : AmountParseResult
    data object TooManyDecimals : AmountParseResult
    data object NotPositive : AmountParseResult
    data object TooLarge : AmountParseResult
}

/**
 * Parses what the user typed into exact centavos.
 *
 * Accepted: plain decimals with a period separator and at most two fractional digits, e.g.
 * `2500` or `2500.50`. Rejected: blanks, zero, negatives, signs, grouping separators,
 * scientific notation, more than two decimals, and values that do not fit in centavos.
 * Uses BigDecimal end to end — never Float or Double — so no amount is ever rounded.
 */
object AmountParser {
    // ASCII digits only; \d would also accept other scripts' digits.
    private val plainDecimal = Regex("[0-9]+(\\.[0-9]{1,2})?")
    private val tooManyDecimals = Regex("[0-9]+\\.[0-9]{3,}")

    fun parse(raw: String): AmountParseResult {
        val text = raw.trim()
        if (text.isEmpty()) return AmountParseResult.Blank
        if (tooManyDecimals.matches(text)) return AmountParseResult.TooManyDecimals
        if (!plainDecimal.matches(text)) return AmountParseResult.InvalidFormat

        val centavos = try {
            BigDecimal(text).movePointRight(2).longValueExact()
        } catch (_: ArithmeticException) {
            return AmountParseResult.TooLarge
        }
        return if (centavos > 0) AmountParseResult.Valid(centavos) else AmountParseResult.NotPositive
    }

    /** The editable text for a stored amount, in the same format the parser accepts. */
    fun toInputText(centavos: Long): String = BigDecimal.valueOf(centavos, 2).toPlainString()
}
