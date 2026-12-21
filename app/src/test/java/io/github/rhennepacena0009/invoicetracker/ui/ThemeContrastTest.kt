package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.rhennepacena0009.invoicetracker.ui.theme.DarkColors
import io.github.rhennepacena0009.invoicetracker.ui.theme.DarkAppColors
import io.github.rhennepacena0009.invoicetracker.ui.theme.LightColors
import io.github.rhennepacena0009.invoicetracker.ui.theme.LightAppColors
import io.github.rhennepacena0009.invoicetracker.ui.theme.AppColors
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every text color used on screen must reach 4.5:1 (WCAG AA) on each background it appears on. */
class ThemeContrastTest {

    @Test
    fun `light theme text is readable`() = check(LightColors, LightAppColors)

    @Test
    fun `dark theme text is readable`() = check(DarkColors, DarkAppColors)

    private fun check(colors: ColorScheme, app: AppColors) {
        val paper = colors.surfaceContainerLow
        val selectedRow = colors.secondaryContainer
        mapOf(
            "text on screen" to (colors.onSurface to colors.surface),
            "labels on screen" to (colors.onSurfaceVariant to colors.surface),
            "labels on paper" to (colors.onSurfaceVariant to paper),
            "error on screen" to (colors.error to colors.surface),
            "error on paper" to (colors.error to paper),
            "button text" to (colors.onPrimary to colors.primary),
            "text button on screen" to (colors.primary to colors.surface),
            "selected row text" to (colors.onSecondaryContainer to selectedRow),
            "unpaid total" to (app.onSummaryContainer to app.summaryContainer),
            "unpaid label" to (app.onUnpaidContainer to app.unpaidContainer),
            "overdue label" to (colors.onError to colors.error),
            "paid on paper" to (app.paid to paper),
            "paid on a selected row" to (app.paid to selectedRow),
        ).forEach { (name, pair) ->
            val ratio = contrast(pair.first, pair.second)
            assertTrue("$name is only $ratio:1", ratio >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (darker, lighter) = listOf(a.luminance(), b.luminance()).sorted()
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
