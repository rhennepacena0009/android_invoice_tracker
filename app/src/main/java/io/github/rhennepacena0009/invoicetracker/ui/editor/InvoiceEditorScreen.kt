package io.github.rhennepacena0009.invoicetracker.ui.editor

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

/** Slice 2 placeholder so navigation can be exercised; the real form arrives in slice 3. */
@Composable
fun InvoiceEditorRoute(invoiceId: Long?, onDone: () -> Unit) {
    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(if (invoiceId == null) R.string.editor_title_new else R.string.editor_title_edit),
                onBack = onDone,
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
            Text("Editor for invoice id=$invoiceId")
        }
    }
}
