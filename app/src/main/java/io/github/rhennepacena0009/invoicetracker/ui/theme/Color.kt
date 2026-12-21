package io.github.rhennepacena0009.invoicetracker.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Built from the launcher icon's blue. Screens sit on `surface`; the "paper" that holds invoice
// data is `surfaceContainerLow`, one clear step lighter in both themes.

internal val LightColors = lightColorScheme(
    primary = Color(0xFF1B59A6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDAE2FF),
    onPrimaryContainer = Color(0xFF003063),
    inversePrimary = Color(0xFFB3C5FE),
    secondary = Color(0xFF575E74),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDBE2FC),
    onSecondaryContainer = Color(0xFF293044),
    tertiary = Color(0xFF006467),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF90F2F5),
    onTertiaryContainer = Color(0xFF003738),
    error = Color(0xFFAE2F2D),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD5),
    onErrorContainer = Color(0xFF7E0010),
    background = Color(0xFFF1F2F8),
    onBackground = Color(0xFF1A1B20),
    surface = Color(0xFFF1F2F8),
    onSurface = Color(0xFF1A1B20),
    surfaceBright = Color(0xFFF8F9FE),
    surfaceDim = Color(0xFFD8DAE0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF5F6FC),
    surfaceContainerHigh = Color(0xFFECEEF4),
    surfaceContainerHighest = Color(0xFFE1E2E8),
    inverseSurface = Color(0xFF2F3035),
    inverseOnSurface = Color(0xFFEFF0F7),
    surfaceVariant = Color(0xFFDFE2EF),
    onSurfaceVariant = Color(0xFF4F525D),
    outline = Color(0xFF747782),
    outlineVariant = Color(0xFFC9CCD9),
    scrim = Color(0xFF000000),
    surfaceTint = Color(0xFF1B59A6),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFB3C5FE),
    onPrimary = Color(0xFF002C5B),
    primaryContainer = Color(0xFF00468B),
    onPrimaryContainer = Color(0xFFDAE2FF),
    inversePrimary = Color(0xFF1B59A6),
    secondary = Color(0xFFBFC6E0),
    onSecondary = Color(0xFF293044),
    secondaryContainer = Color(0xFF3F465C),
    onSecondaryContainer = Color(0xFFDBE2FC),
    tertiary = Color(0xFF73D6D8),
    onTertiary = Color(0xFF003738),
    tertiaryContainer = Color(0xFF004F51),
    onTertiaryContainer = Color(0xFF90F2F5),
    error = Color(0xFFFFB4AA),
    onError = Color(0xFF69000A),
    errorContainer = Color(0xFF900C18),
    onErrorContainer = Color(0xFFFFDAD5),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE1E2E8),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE1E2E8),
    surfaceBright = Color(0xFF38393E),
    surfaceDim = Color(0xFF121318),
    surfaceContainerLowest = Color(0xFF0D0E13),
    surfaceContainerLow = Color(0xFF202126),
    surfaceContainer = Color(0xFF27282C),
    surfaceContainerHigh = Color(0xFF2D2E33),
    surfaceContainerHighest = Color(0xFF38393E),
    inverseSurface = Color(0xFFE1E2E8),
    inverseOnSurface = Color(0xFF2F3035),
    surfaceVariant = Color(0xFF444651),
    onSurfaceVariant = Color(0xFFBEC0CD),
    outline = Color(0xFF8D909C),
    outlineVariant = Color(0xFF444651),
    scrim = Color(0xFF000000),
    surfaceTint = Color(0xFFB3C5FE),
)

/** Colors Material has no roles for. Payment status is always stated in text too. */
@Immutable
data class AppColors(
    val summaryContainer: Color,
    val onSummaryContainer: Color,
    val unpaidContainer: Color,
    val onUnpaidContainer: Color,
    val paid: Color,
)

internal val LightAppColors = AppColors(
    summaryContainer = Color(0xFF1B59A6),
    onSummaryContainer = Color(0xFFFFFFFF),
    unpaidContainer = Color(0xFFFFDDB7),
    onUnpaidContainer = Color(0xFF5C3B03),
    paid = Color(0xFF006140),
)

internal val DarkAppColors = AppColors(
    summaryContainer = Color(0xFF00468B),
    onSummaryContainer = Color(0xFFDAE2FF),
    unpaidContainer = Color(0xFF563A12),
    onUnpaidContainer = Color(0xFFFFD6A6),
    paid = Color(0xFF84D1AA),
)

internal val LocalAppColors = staticCompositionLocalOf { LightAppColors }
