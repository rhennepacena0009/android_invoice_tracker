package io.github.rhennepacena0009.invoicetracker.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.ui.theme.appColors

/** The receipt's paid status, as a rubber stamp. Screen readers hear a plain "Paid". */
@Composable
internal fun PaidStamp(modifier: Modifier = Modifier) {
    val paid = stringResource(R.string.status_paid)
    val ink = MaterialTheme.appColors.paid
    Surface(
        modifier = modifier
            // Room for the tilted corners, which would otherwise be cut off while it fades in.
            .padding(horizontal = 3.dp, vertical = 6.dp)
            .rotate(-8f)
            .clearAndSetSemantics { text = AnnotatedString(paid) },
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
        contentColor = ink,
        border = BorderStroke(2.dp, ink),
    ) {
        Text(
            text = paid.uppercase(),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}
