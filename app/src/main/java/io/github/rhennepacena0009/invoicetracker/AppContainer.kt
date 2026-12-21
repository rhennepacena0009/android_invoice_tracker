package io.github.rhennepacena0009.invoicetracker

import android.content.Context
import io.github.rhennepacena0009.invoicetracker.data.backup.BackupRepository
import io.github.rhennepacena0009.invoicetracker.data.backup.ContentResolverStreams
import io.github.rhennepacena0009.invoicetracker.data.backup.LocalBackupRepository
import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceDatabase
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.RoomInvoiceRepository
import io.github.rhennepacena0009.invoicetracker.model.currentDateFlow
import io.github.rhennepacena0009.invoicetracker.sampledata.SampleDataLoader
import io.github.rhennepacena0009.invoicetracker.sampledata.createSampleDataLoader
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.time.Clock
import java.time.LocalDate

/** Manual dependency injection: one app-scoped database and its repositories. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: InvoiceDatabase by lazy { InvoiceDatabase.create(appContext) }

    val invoiceRepository: InvoiceRepository by lazy {
        RoomInvoiceRepository(database.invoiceDao(), Clock.systemUTC())
    }

    val backupRepository: BackupRepository by lazy {
        LocalBackupRepository(
            dao = database.invoiceDao(),
            streams = ContentResolverStreams(appContext.contentResolver),
            safetyDir = File(appContext.filesDir, LocalBackupRepository.SAFETY_DIR_NAME),
            clock = Clock.systemUTC(),
            appVersion = appVersion(),
        )
    }

    val today: Flow<LocalDate> = currentDateFlow(Clock.systemUTC())

    @Suppress("DEPRECATION") // The flags overload is API 33+; minSdk is 26.
    private fun appVersion(): String =
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()

    /** Null in release builds. */
    val sampleDataLoader: SampleDataLoader? = createSampleDataLoader { database }
}
