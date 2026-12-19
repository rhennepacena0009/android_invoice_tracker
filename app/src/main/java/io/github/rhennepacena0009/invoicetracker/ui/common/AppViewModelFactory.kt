package io.github.rhennepacena0009.invoicetracker.ui.common

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.rhennepacena0009.invoicetracker.AppContainer
import io.github.rhennepacena0009.invoicetracker.InvoiceTrackerApplication

/** Lets ViewModel factories reach the app's manual DI container. */
val CreationExtras.appContainer: AppContainer
    get() = (checkNotNull(this[APPLICATION_KEY]) as InvoiceTrackerApplication).container
