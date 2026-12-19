package io.github.rhennepacena0009.invoicetracker.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorRoute
import io.github.rhennepacena0009.invoicetracker.ui.listdetail.InvoiceListDetailRoute

/** The whole app flow. Screens get lambdas, never the NavController. */
@Composable
fun InvoiceNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = InvoicesDestination, modifier = modifier) {
        composable<InvoicesDestination> {
            InvoiceListDetailRoute(
                onNewInvoice = { navController.navigate(NewInvoiceDestination) },
                onEditInvoice = { id -> navController.navigate(EditInvoiceDestination(id)) },
            )
        }
        composable<NewInvoiceDestination> {
            InvoiceEditorRoute(invoiceId = null, onDone = { navController.popBackStack() })
        }
        composable<EditInvoiceDestination> { entry ->
            val route = entry.toRoute<EditInvoiceDestination>()
            InvoiceEditorRoute(invoiceId = route.invoiceId, onDone = { navController.popBackStack() })
        }
    }
}
