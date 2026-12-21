package io.github.rhennepacena0009.invoicetracker.ui.listdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rhennepacena0009.invoicetracker.R
import io.github.rhennepacena0009.invoicetracker.ui.common.StatusMessage
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailRoute
import io.github.rhennepacena0009.invoicetracker.ui.detail.InvoiceDetailViewModel
import io.github.rhennepacena0009.invoicetracker.ui.list.InvoiceListRoute
import kotlinx.coroutines.launch

/**
 * The invoice list and the selected invoice. Phones show one pane at a time with normal Back
 * behavior; wide windows show both. Only the selected invoice's ID is kept in saved state, so the
 * selection survives rotation and folding.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun InvoiceListDetailRoute(
    onNewInvoice: () -> Unit,
    onEditInvoice: (Long) -> Unit,
    onOpenBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<Long>(scaffoldDirective = paneDirectiveWithoutAutoFocus())
    val scope = rememberCoroutineScope()
    // Held above the panes, so the scroll position survives while the detail pane covers the list.
    val listState = rememberLazyListState()

    val selectedId = navigator.currentDestination?.contentKey
    val bothVisible = navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded &&
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded

    NavigableListDetailPaneScaffold(
        navigator = navigator,
        // Fills the gap between panes; the window behind it stays light even in dark theme.
        modifier = modifier.background(MaterialTheme.colorScheme.background),
        listPane = {
            AnimatedPane {
                InvoiceListRoute(
                    onNewInvoice = onNewInvoice,
                    onOpenBackup = onOpenBackup,
                    onInvoiceClick = { id ->
                        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) }
                    },
                    // Highlighting a row only helps when its details are visible next to it.
                    selectedInvoiceId = selectedId.takeIf { bothVisible },
                    listState = listState,
                )
            }
        },
        detailPane = {
            AnimatedPane {
                if (selectedId == null) {
                    DetailPlaceholder()
                } else {
                    key(selectedId) {
                        DetailPane(
                            invoiceId = selectedId,
                            onEdit = { onEditInvoice(selectedId) },
                            onBack = if (bothVisible) null else ({ scope.launch { navigator.navigateBack() } }),
                        )
                    }
                }
            }
        },
    )
}

/**
 * The scaffold's usual layout directive, except that it doesn't move focus into the shown pane.
 * That auto-focus landed on the list's search field every time the list came back (from the form,
 * the backup screen or an invoice), opening the keyboard over the list on a phone. `copy` can't
 * change this one setting, so every other field is carried over by hand.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun paneDirectiveWithoutAutoFocus(): PaneScaffoldDirective {
    val defaults = calculatePaneScaffoldDirective(currentWindowAdaptiveInfoV2())
    return remember(defaults) {
        PaneScaffoldDirective(
            maxHorizontalPartitions = defaults.maxHorizontalPartitions,
            horizontalPartitionSpacerSize = defaults.horizontalPartitionSpacerSize,
            maxVerticalPartitions = defaults.maxVerticalPartitions,
            verticalPartitionSpacerSize = defaults.verticalPartitionSpacerSize,
            defaultPanePreferredWidth = defaults.defaultPanePreferredWidth,
            defaultPanePreferredHeight = defaults.defaultPanePreferredHeight,
            excludedBounds = defaults.excludedBounds,
            shouldAutoFocusCurrentDestination = false,
        )
    }
}

/** Scopes the ViewModel to this selection, so browsing many invoices doesn't pile up ViewModels. */
@Composable
private fun DetailPane(invoiceId: Long, onEdit: () -> Unit, onBack: (() -> Unit)?) {
    val owner = rememberViewModelStoreOwner(savedStateRegistryOwner = null)
    InvoiceDetailRoute(
        invoiceId = invoiceId,
        onEdit = onEdit,
        onBack = onBack,
        viewModel = viewModel(viewModelStoreOwner = owner, factory = InvoiceDetailViewModel.factory(invoiceId)),
    )
}

@Composable
private fun DetailPlaceholder() {
    Surface(Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) {
            StatusMessage(title = stringResource(R.string.detail_placeholder), icon = R.drawable.ic_receipt)
        }
    }
}
