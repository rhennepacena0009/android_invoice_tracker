package io.github.rhennepacena0009.invoicetracker.sampledata

import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase

/** Release builds never offer sample data. */
@Suppress("UNUSED_PARAMETER")
fun createSampleDataLoader(database: () -> InvoiceDatabase): SampleDataLoader? = null
