package io.github.rhennepacena0009.invoicetracker.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupRoute
import io.github.rhennepacena0009.invoicetracker.ui.common.LocalNavAnimatedVisibilityScope
import io.github.rhennepacena0009.invoicetracker.ui.common.LocalSharedTransitionScope
import io.github.rhennepacena0009.invoicetracker.ui.common.newInvoiceFormContainer
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorRoute
import io.github.rhennepacena0009.invoicetracker.ui.listdetail.InvoiceListDetailRoute

private const val MotionMillis = 250

/** The whole app flow. Screens get lambdas, never the NavController. */
@Composable
fun InvoiceNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    SharedTransitionLayout(modifier) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavHost(
                navController = navController,
                startDestination = InvoicesDestination,
                // The form rises over the invoices and drops back; the defaults are a slow 700 ms fade.
                enterTransition = { fadeIn(tween(MotionMillis)) + slideInVertically(tween(MotionMillis)) { it / 10 } },
                exitTransition = {
                    // The invoices stay put while the New invoice button grows over them.
                    if (involvesNewInvoice()) ExitTransition.KeepUntilTransitionsFinished else fadeOut(tween(MotionMillis))
                },
                popEnterTransition = {
                    if (involvesNewInvoice()) EnterTransition.None else fadeIn(tween(MotionMillis))
                },
                popExitTransition = { fadeOut(tween(MotionMillis)) + slideOutVertically(tween(MotionMillis)) { it / 10 } },
            ) {
                composable<InvoicesDestination> {
                    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                        InvoiceListDetailRoute(
                            onNewInvoice = { navController.navigate(NewInvoiceDestination) },
                            onEditInvoice = { id -> navController.navigate(EditInvoiceDestination(id)) },
                            onOpenBackup = { navController.navigate(BackupDestination) },
                        )
                    }
                }
                composable<BackupDestination> {
                    BackupRoute(onBack = { navController.popBackStack() })
                }
                // The shared container does the whole animation, so the destination itself doesn't move.
                composable<NewInvoiceDestination>(
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.KeepUntilTransitionsFinished },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.KeepUntilTransitionsFinished },
                ) {
                    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                        InvoiceEditorRoute(
                            invoiceId = null,
                            onDone = { navController.popBackStack() },
                            modifier = Modifier.newInvoiceFormContainer(),
                        )
                    }
                }
                composable<EditInvoiceDestination> { entry ->
                    val route = entry.toRoute<EditInvoiceDestination>()
                    InvoiceEditorRoute(invoiceId = route.invoiceId, onDone = { navController.popBackStack() })
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.involvesNewInvoice(): Boolean =
    initialState.destination.hasRoute<NewInvoiceDestination>() || targetState.destination.hasRoute<NewInvoiceDestination>()
