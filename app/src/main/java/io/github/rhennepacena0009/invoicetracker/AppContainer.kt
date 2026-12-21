package io.github.rhennepacena0009.invoicetracker

import android.content.Context
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.model.currentDateFlow
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataLoader
import io.github.rhennepacena0009.invoicetracker.sampledata.createSampleDataLoader
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.LocalDate

/** Manual dependency injection: one app-scoped database and repository. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: InvoiceDatabase by lazy { InvoiceDatabase.create(appContext) }

    val invoiceRepository: InvoiceRepository by lazy {
        RoomInvoiceRepository(database.invoiceDao(), Clock.systemUTC())
    }

    val today: Flow<LocalDate> = currentDateFlow(Clock.systemUTC())

    /** Null in release builds. */
    val sampleDataLoader: SampleDataLoader? = createSampleDataLoader { database }
}
