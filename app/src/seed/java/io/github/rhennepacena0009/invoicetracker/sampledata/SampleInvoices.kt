package io.github.rhennepacena0009.invoicetracker.sampledata

import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import kotlin.random.Random

/** Deterministic, obviously fictional invoices: same rows on every run for the same day. */
internal object SampleInvoices {
    const val COUNT = 1_000
    const val NUMBER_PREFIX = "SAMPLE-"

    private val clients = listOf(
        "Sample Studio", "Example Bakery", "Demo Hardware", "Placeholder Cafe",
        "Mock Print Shop", "Fictional Florist", "Test Kitchen Co.", "Specimen Tailoring",
        "Dummy Data Labs", "Prototype Repairs", "Lorem Ipsum Books", "Pretend Plumbing",
    )

    fun generate(clock: Clock, count: Int = COUNT): List<InvoiceEntity> {
        val random = Random(2026)
        val today = LocalDate.now(clock)
        val now = clock.instant()
        return (1..count).map { n ->
            val dueDate = today.plusDays(random.nextLong(-120, 121))
            val overdueOrPast = dueDate.isBefore(today)
            val paid = random.nextInt(100) < if (overdueOrPast) 70 else 15
            InvoiceEntity(
                invoiceNumber = NUMBER_PREFIX + n.toString().padStart(4, '0'),
                clientName = clients[random.nextInt(clients.size)],
                // ₱500.00 to ₱150,000.00, in whole centavos.
                amountCentavos = random.nextLong(50_000, 15_000_001),
                dueDateEpochDay = dueDate.toEpochDay(),
                paidAtEpochMillis = if (paid) now.minus(Duration.ofHours(random.nextLong(1, 24L * 60))).toEpochMilli() else null,
            )
        }
    }
}
