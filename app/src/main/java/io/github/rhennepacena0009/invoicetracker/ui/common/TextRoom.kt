package io.github.rhennepacena0009.invoicetracker.ui.common

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/**
 * True when this box is narrower than [width] once text size is taken into account, so a 360 dp
 * phone at 200% text counts like a 180 dp one. Layouts use it to stack side-by-side text instead
 * of squeezing a name to one letter per line or breaking an amount across lines.
 */
@Composable
fun BoxWithConstraintsScope.isNarrowerForTextThan(width: Dp): Boolean =
    maxWidth / LocalDensity.current.fontScale < width
