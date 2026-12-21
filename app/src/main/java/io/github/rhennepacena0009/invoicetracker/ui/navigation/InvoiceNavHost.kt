package io.github.rhennepacena0009.invoicetracker.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupRoute
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorRoute
import io.github.rhennepacena0009.invoicetracker.ui.listdetail.InvoiceListDetailRoute

private const val MotionMillis = 250

/** The whole app flow. Screens get lambdas, never the NavController. */
@Composable
fun InvoiceNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = InvoicesDestination,
        modifier = modifier,
        // The form rises over the invoices and drops back; the defaults are a slow 700 ms fade.
        enterTransition = { fadeIn(tween(MotionMillis)) + slideInVertically(tween(MotionMillis)) { it / 10 } },
        exitTransition = { fadeOut(tween(MotionMillis)) },
        popEnterTransition = { fadeIn(tween(MotionMillis)) },
        popExitTransition = { fadeOut(tween(MotionMillis)) + slideOutVertically(tween(MotionMillis)) { it / 10 } },
    ) {
        composable<InvoicesDestination> {
            InvoiceListDetailRoute(
                onNewInvoice = { navController.navigate(NewInvoiceDestination) },
                onEditInvoice = { id -> navController.navigate(EditInvoiceDestination(id)) },
                onOpenBackup = { navController.navigate(BackupDestination) },
            )
        }
        composable<BackupDestination> {
            BackupRoute(onBack = { navController.popBackStack() })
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
