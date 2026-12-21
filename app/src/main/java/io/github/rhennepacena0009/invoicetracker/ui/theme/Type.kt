package io.github.rhennepacena0009.invoicetracker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

/** The Material scale with firmer headings, so names and amounts lead and labels recede. */
internal val AppTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Medium),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** Equal-width digits, so amounts line up from row to row. */
val TextStyle.tabularFigures: TextStyle get() = copy(fontFeatureSettings = "tnum")
