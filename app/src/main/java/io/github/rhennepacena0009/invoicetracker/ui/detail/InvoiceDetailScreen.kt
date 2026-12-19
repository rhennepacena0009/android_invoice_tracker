package io.github.rhennepacena0009.invoicetracker.ui.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.ui.common.BackTopAppBar

/** Slice 2 placeholder so navigation can be exercised; the real detail screen arrives in slice 4. */
@Composable
fun InvoiceDetailRoute(invoiceId: Long, onEdit: () -> Unit, onBack: () -> Unit) {
    Scaffold(topBar = { BackTopAppBar(title = stringResource(R.string.detail_title), onBack = onBack) }) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
            Text("Detail for invoice id=$invoiceId")
        }
    }
}
