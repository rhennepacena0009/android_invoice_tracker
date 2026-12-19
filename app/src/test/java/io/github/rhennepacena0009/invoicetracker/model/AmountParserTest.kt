package io.github.rhennepacena0009.invoicetracker.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AmountParserTest {

    @Test
    fun `plain decimals convert to exact centavos`() {
        assertEquals(AmountParseResult.Valid(250_050), AmountParser.parse("2500.50"))
        assertEquals(AmountParseResult.Valid(250_000), AmountParser.parse("2500"))
        assertEquals(AmountParseResult.Valid(250_050), AmountParser.parse("2500.5"))
        assertEquals(AmountParseResult.Valid(1), AmountParser.parse("0.01"))
        assertEquals(AmountParseResult.Valid(250_000), AmountParser.parse(" 2500 "))
    }

    @Test
    fun `blank input is required`() {
        assertEquals(AmountParseResult.Blank, AmountParser.parse(""))
        assertEquals(AmountParseResult.Blank, AmountParser.parse("   "))
    }

    @Test
    fun `zero is rejected`() {
        assertEquals(AmountParseResult.NotPositive, AmountParser.parse("0"))
        assertEquals(AmountParseResult.NotPositive, AmountParser.parse("0.00"))
    }

    @Test
    fun `negatives, signs, separators and notation are rejected`() {
        listOf("-1", "+5", "2,500", "2 500", "1e3", "1E3", "abc", ".5", "5.", "₱100", "١٠٠", "1.2.3").forEach {
            assertEquals("input '$it'", AmountParseResult.InvalidFormat, AmountParser.parse(it))
        }
    }

    @Test
    fun `more than two decimals is rejected`() {
        assertEquals(AmountParseResult.TooManyDecimals, AmountParser.parse("1.001"))
        assertEquals(AmountParseResult.TooManyDecimals, AmountParser.parse("2500.505"))
    }

    @Test
    fun `values that overflow centavos are rejected, not wrapped`() {
        // Long.MAX_VALUE centavos is 92233720368547758.07 pesos.
        assertEquals(AmountParseResult.Valid(Long.MAX_VALUE), AmountParser.parse("92233720368547758.07"))
        assertEquals(AmountParseResult.TooLarge, AmountParser.parse("92233720368547758.08"))
        assertEquals(AmountParseResult.TooLarge, AmountParser.parse("99999999999999999999999"))
    }

    @Test
    fun `stored amounts round-trip through the edit field`() {
        listOf(1L, 250_000L, 250_050L, 275_005L, Long.MAX_VALUE).forEach { centavos ->
            assertEquals(AmountParseResult.Valid(centavos), AmountParser.parse(AmountParser.toInputText(centavos)))
        }
        assertEquals("2500.50", AmountParser.toInputText(250_050))
    }
}
