package io.github.rhennepacena0009.invoicetracker.sampledata

import io.github.rhennepacena0009.invoicetracker.data.local.InvoiceEntity
import io.github.rhennepacena0009.invoicetracker.model.PaymentMethod
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import kotlin.random.Random

/** A fictional invoice and the payments recorded against it (amount in centavos, epoch millis). */
internal data class SampleInvoice(
    val invoice: InvoiceEntity,
    val payments: List<SamplePayment>,
)

internal data class SamplePayment(
    val amountCentavos: Long,
    val recordedAtEpochMillis: Long,
    val method: PaymentMethod? = null,
)

/** Deterministic, obviously fictional invoices: same rows on every run for the same day. */
internal object SampleInvoices {
    const val COUNT = 1_000
    const val NUMBER_PREFIX = "SAMPLE-"

    private val clients = listOf(
        "Sample Studio", "Example Bakery", "Demo Hardware", "Placeholder Cafe",
        "Mock Print Shop", "Fictional Florist", "Test Kitchen Co.", "Specimen Tailoring",
        "Dummy Data Labs", "Prototype Repairs", "Lorem Ipsum Books", "Pretend Plumbing",
    )

    fun generate(clock: Clock, count: Int = COUNT): List<SampleInvoice> {
        val random = Random(2026)
        val today = LocalDate.now(clock)
        val now = clock.instant()
        return (1..count).map { n ->
            val dueDate = today.plusDays(random.nextLong(-120, 121))
            // ₱500.00 to ₱150,000.00, in whole centavos.
            val amount = random.nextLong(50_000, 15_000_001)
            val roll = random.nextInt(100)
            val pastDue = dueDate.isBefore(today)
            val payments = when {
                // Mostly settled once past due; a few settled early.
                roll < if (pastDue) 65 else 12 -> listOf(amount)
                // Some partly paid: one or two payments that leave a balance.
                roll < if (pastDue) 80 else 25 -> {
                    val first = amount * random.nextLong(20, 60) / 100
                    if (random.nextBoolean()) listOf(first) else listOf(first, (amount - first) / 2)
                }
                else -> emptyList()
            }
            SampleInvoice(
                invoice = InvoiceEntity(
                    uid = "sample-$n",
                    invoiceNumber = NUMBER_PREFIX + n.toString().padStart(4, '0'),
                    clientName = clients[random.nextInt(clients.size)],
                    amountCentavos = amount,
                    dueDateEpochDay = dueDate.toEpochDay(),
                    updatedAtEpochMillis = now.toEpochMilli(),
                ),
                payments = payments.mapIndexed { i, amountPaid ->
                    SamplePayment(
                        amountPaid,
                        now.minus(Duration.ofHours(random.nextLong(1, 24L * 60))).toEpochMilli(),
                        // Not drawn from [random], so the amounts and dates stay what they were.
                        method = PaymentMethod.entries[(n + i) % PaymentMethod.entries.size],
                    )
                },
            )
        }
    }
}
