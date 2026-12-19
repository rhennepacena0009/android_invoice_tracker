package io.github.rhennepacena0009.invoicetracker.sampledata

/**
 * Adds fictional invoices for performance spot checks. Only debug and benchmark builds provide
 * one (see src/seed); release builds get null from [createSampleDataLoader] and contain no
 * generator code.
 */
fun interface SampleDataLoader {
    suspend fun addSampleInvoices(): SampleDataResult
}

sealed interface SampleDataResult {
    data class Added(val count: Int) : SampleDataResult

    /** The sample numbers already exist; nothing was added. */
    data object AlreadyAdded : SampleDataResult
}
