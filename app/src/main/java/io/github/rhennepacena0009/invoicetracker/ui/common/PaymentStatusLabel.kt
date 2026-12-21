package io.github.rhennepacena0009.invoicetracker.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.model.PaymentStatus
import io.github.rhennepacena0009.invoicetracker.ui.theme.appColors

/**
 * Status is always spelled out in text; color only reinforces it. Unpaid and Overdue still need
 * action, so they get a filled label; Partly paid is outlined; Paid is done and stays quiet; Void
 * is neutral.
 */
@Composable
fun PaymentStatusLabel(status: PaymentStatus, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.appColors
    when (status) {
        PaymentStatus.Paid -> Row(
            modifier = modifier.padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Sized in sp, so the check grows with the text next to it.
            val iconSize = with(LocalDensity.current) { 16.sp.toDp() }
            Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(iconSize), tint = colors.paid)
            Text(stringResource(R.string.status_paid), color = colors.paid, style = MaterialTheme.typography.labelLarge)
        }
        // Some money is in, so it is drawn in the paid color, but outlined: it isn't done yet.
        PaymentStatus.PartiallyPaid -> Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.small,
            color = Color.Transparent,
            contentColor = colors.paid,
            border = BorderStroke(1.dp, colors.paid),
        ) {
            Text(
                text = stringResource(R.string.status_partially_paid),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp),
            )
        }
        PaymentStatus.Unpaid -> FilledLabel(
            text = stringResource(R.string.status_unpaid),
            container = colors.unpaidContainer,
            content = colors.onUnpaidContainer,
            modifier = modifier,
        )
        // Out of the books: neutral and outlined, never an alarm color.
        PaymentStatus.Void -> Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.small,
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Text(
                text = stringResource(R.string.status_void),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp),
            )
        }
        PaymentStatus.Overdue -> FilledLabel(
            text = stringResource(R.string.status_overdue),
            container = MaterialTheme.colorScheme.error,
            content = MaterialTheme.colorScheme.onError,
            modifier = modifier,
        )
    }
}

@Composable
private fun FilledLabel(text: String, container: Color, content: Color, modifier: Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.small, color = container, contentColor = content) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
