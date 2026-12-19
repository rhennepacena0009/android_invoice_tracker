package io.github.rhennepacena0009.invoicetracker.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.rhennepacena0009.invoicetracker.R

/** Status is always spelled out in text; color only reinforces it. */
@Composable
fun PaymentStatusLabel(isPaid: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = if (isPaid) colors.primaryContainer else colors.surfaceContainerHighest,
        contentColor = if (isPaid) colors.onPrimaryContainer else colors.onSurfaceVariant,
    ) {
        Text(
            text = stringResource(if (isPaid) R.string.status_paid else R.string.status_unpaid),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
