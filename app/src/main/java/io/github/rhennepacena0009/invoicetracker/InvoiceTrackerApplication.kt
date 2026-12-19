package io.github.rhennepacena0009.invoicetracker

import android.app.Application

class InvoiceTrackerApplication : Application() {
    /** Created eagerly but cheaply; the database itself opens lazily on first use. */
    val container: AppContainer by lazy { AppContainer(this) }
}
