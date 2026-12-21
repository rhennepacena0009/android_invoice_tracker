package io.github.rhennepacena0009.invoicetracker.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe routes. Only a stable invoice ID crosses screens; each screen loads its own data.

/** List and detail together: one pane on phones, side by side on wide windows. */
@Serializable
data object InvoicesDestination

@Serializable
data object NewInvoiceDestination

@Serializable
data class EditInvoiceDestination(val invoiceId: Long)

@Serializable
data object BackupDestination
