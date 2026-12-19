package io.github.rhennepacena0009.invoicetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.rhennepacena0009.invoicetracker.ui.navigation.InvoiceNavHost
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme

/** Single activity; every screen is a Compose destination in [InvoiceNavHost]. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            InvoiceTrackerTheme {
                InvoiceNavHost()
            }
        }
    }
}
