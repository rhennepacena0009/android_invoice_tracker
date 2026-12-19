package io.github.rhennepacena0009.invoicetracker.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe routes. Only a stable invoice ID crosses screens; each screen loads its own data.

@Serializable
data object InvoiceListDestination

@Serializable
data object NewInvoiceDestination

@Serializable
data class EditInvoiceDestination(val invoiceId: Long)

@Serializable
data class InvoiceDetailDestination(val invoiceId: Long)
