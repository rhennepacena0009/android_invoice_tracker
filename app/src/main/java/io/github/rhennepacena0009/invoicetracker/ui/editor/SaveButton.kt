package io.github.rhennepacena0009.invoicetracker.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.rhennepacena0009.invoicetracker.R
import kotlinx.coroutines.delay

internal enum class SaveStatus { Idle, Saving, Saved }

private const val ShrinkMillis = 300
private const val CheckMillis = 300
private const val HoldMillis = 350L

/**
 * Shrinks to a circle while saving. Once the invoice is stored, the fill clears to an outline and a
 * check draws itself; [onSavedShown] then runs. A failed save grows back into the Save button.
 */
@Composable
internal fun SaveButton(
    status: SaveStatus,
    enabled: Boolean,
    onClick: () -> Unit,
    onSavedShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shrink = remember { Animatable(if (status == SaveStatus.Idle) 0f else 1f) }
    val check = remember { Animatable(0f) }
    val currentOnSavedShown by rememberUpdatedState(onSavedShown)
    LaunchedEffect(status) {
        when (status) {
            SaveStatus.Idle -> {
                check.snapTo(0f)
                shrink.animateTo(0f, tween(ShrinkMillis))
            }
            SaveStatus.Saving -> shrink.animateTo(1f, tween(ShrinkMillis))
            SaveStatus.Saved -> {
                shrink.animateTo(1f, tween(ShrinkMillis))
                check.animateTo(1f, tween(CheckMillis))
                // Still shown when the phone's animations are turned off and the steps above are instant.
                delay(HoldMillis)
                currentOnSavedShown()
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    val fill = colors.primary.copy(alpha = 1f - check.value)
    val label = stringResource(
        when (status) {
            SaveStatus.Idle -> R.string.action_save
            SaveStatus.Saving -> R.string.action_saving
            SaveStatus.Saved -> R.string.action_saved
        },
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        Button(
            onClick = onClick,
            enabled = enabled && status == SaveStatus.Idle,
            shape = CircleShape,
            // Saving isn't "unavailable", so the button keeps its color while it works.
            colors = if (status == SaveStatus.Idle) {
                ButtonDefaults.buttonColors()
            } else {
                ButtonDefaults.buttonColors(disabledContainerColor = fill, disabledContentColor = colors.onPrimary)
            },
            border = if (check.value > 0f) BorderStroke(3.dp, colors.primary) else null,
            contentPadding = PaddingValues(vertical = 8.dp),
            modifier = Modifier
                .layout { measurable, constraints ->
                    // From the full width down to the button's own height, which makes it a circle.
                    val diameter = measurable.minIntrinsicHeight(constraints.maxWidth)
                    val width = lerp(constraints.maxWidth, diameter, shrink.value)
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                .heightIn(min = 56.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.semantics {
                    text = AnnotatedString(label)
                    if (status != SaveStatus.Idle) liveRegion = LiveRegionMode.Polite
                },
            ) {
                // Gone by halfway, before the circle gets too narrow for it.
                val textAlpha = (1f - 2f * shrink.value).coerceIn(0f, 1f)
                Text(
                    text = stringResource(R.string.action_save),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (textAlpha == 1f) Color.Unspecified else colors.onPrimary.copy(alpha = textAlpha),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                if (status == SaveStatus.Saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp).clearAndSetSemantics {},
                        color = colors.onPrimary.copy(alpha = shrink.value),
                        strokeWidth = 3.dp,
                    )
                }
                if (check.value > 0f) CheckMark(progress = { check.value }, color = colors.primary)
            }
        }
    }
}

/** A check drawn in one stroke, [progress] of the way from its short end. */
@Composable
private fun CheckMark(progress: () -> Float, color: Color) {
    Canvas(Modifier.size(28.dp)) {
        val start = Offset(size.width * 0.18f, size.height * 0.53f)
        val corner = Offset(size.width * 0.41f, size.height * 0.75f)
        val end = Offset(size.width * 0.83f, size.height * 0.29f)
        val turn = 0.35f // the short stroke's share of the whole length
        val drawn = progress()
        val path = Path().apply {
            moveTo(start.x, start.y)
            val first = lerp(start, corner, (drawn / turn).coerceAtMost(1f))
            lineTo(first.x, first.y)
            if (drawn > turn) {
                val second = lerp(corner, end, (drawn - turn) / (1f - turn))
                lineTo(second.x, second.y)
            }
        }
        drawPath(path, color, style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
