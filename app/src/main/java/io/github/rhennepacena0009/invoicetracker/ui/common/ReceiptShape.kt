package io.github.rhennepacena0009.invoicetracker.ui.common

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Paper with a torn bottom edge, like the receipt on the launcher icon. */
object ReceiptShape : Shape {
    private val Corner = 20.dp
    private val ToothWidth = 14.dp

    /** Space the torn edge takes up; pad content by at least this much at the bottom. */
    val ToothHeight = 7.dp

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val corner = Corner.toPx().coerceAtMost(size.minDimension / 2)
        val teeth = (size.width / ToothWidth.toPx()).roundToInt().coerceAtLeast(1)
        val toothWidth = size.width / teeth
        val notchY = size.height - ToothHeight.toPx()
        Outline.Generic(
            Path().apply {
                moveTo(0f, corner)
                arcTo(Rect(0f, 0f, corner * 2, corner * 2), 180f, 90f, forceMoveTo = false)
                arcTo(Rect(size.width - corner * 2, 0f, size.width, corner * 2), 270f, 90f, forceMoveTo = false)
                lineTo(size.width, notchY)
                for (tooth in teeth - 1 downTo 0) {
                    lineTo((tooth + 0.5f) * toothWidth, size.height)
                    lineTo(tooth * toothWidth, notchY)
                }
                close()
            },
        )
    }
}
