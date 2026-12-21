package io.github.rhennepacena0009.invoicetracker.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.RemeasureToBounds
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.scaleToBounds
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/*
 * The New invoice button grows into the form, and the form shrinks back into the button
 * (Material's container transform). Both ends find each other through these locals; screens shown
 * outside the app's NavHost (previews, screen tests) have none, so the modifiers do nothing there.
 */

/** Set once around the NavHost. */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * The destination's own enter/exit scope. Provided per destination, because a list pane nested
 * inside the adaptive scaffold has its own, unrelated AnimatedVisibilityScope.
 */
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

internal const val ContainerTransformMillis = 400

/** The button fades out over the first part of the way, and back in over the last part. */
private const val ButtonFadeMillis = ContainerTransformMillis * 3 / 10

private const val NewInvoiceKey = "new-invoice-container"

/** Matches Material 3's extended FAB (large corner). The form's corners square off as it grows. */
private val ButtonCorner = 16.dp

private val EmphasizedBounds = BoundsTransform { _, _ ->
    tween(ContainerTransformMillis, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
}

/** Put on the New invoice button. */
@Composable
fun Modifier.newInvoiceButtonContainer(): Modifier = newInvoiceContainer(isButton = true)

/** Put on the root of the new-invoice form. */
@Composable
fun Modifier.newInvoiceFormContainer(): Modifier = newInvoiceContainer(isButton = false)

@Composable
private fun Modifier.newInvoiceContainer(isButton: Boolean): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    // While this end is settled it has its own corners; it morphs to the other end's as it leaves.
    val settled = if (isButton) ButtonCorner else 0.dp
    val travelling = if (isButton) 0.dp else ButtonCorner
    val corner by visibility.transition.animateDp(
        transitionSpec = { tween(ContainerTransformMillis) },
        label = "container corner",
    ) { state -> if (state == EnterExitState.Visible) settled else travelling }
    val clip = remember(shared, corner) { with(shared) { OverlayClip(RoundedCornerShape(corner)) } }

    return with(shared) {
        this@newInvoiceContainer.sharedBounds(
            sharedContentState = rememberSharedContentState(NewInvoiceKey),
            animatedVisibilityScope = visibility,
            // The form stays opaque and the button fades on top of it, so the list never shows
            // through the growing shape: the button's colour gives way to the form.
            enter = if (isButton) {
                fadeIn(tween(ButtonFadeMillis, delayMillis = ContainerTransformMillis - ButtonFadeMillis, easing = LinearOutSlowInEasing))
            } else {
                EnterTransition.None
            },
            exit = if (isButton) fadeOut(tween(ButtonFadeMillis, easing = FastOutLinearInEasing)) else ExitTransition.None,
            boundsTransform = EmphasizedBounds,
            // The button keeps its label's size while its shape stretches; the form is laid out once
            // at full size and scaled, top first, instead of being squeezed into the button.
            resizeMode = if (isButton) RemeasureToBounds else scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            zIndexInOverlay = if (isButton) 1f else 0f,
            clipInOverlayDuringTransition = clip,
        )
    }
}
