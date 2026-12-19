package io.github.rhennepacena0009.invoicetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            InvoiceTrackerTheme {
                PlaceholderScreen()
            }
        }
    }
}

/** Slice 0 placeholder; replaced by the real Invoice List in slice 2. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceholderScreen() {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.invoice_list_title)) }) },
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.invoice_list_empty))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceholderScreenPreview() {
    InvoiceTrackerTheme(dynamicColor = false) { PlaceholderScreen() }
}
