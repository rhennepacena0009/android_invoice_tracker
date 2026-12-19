package io.github.rhennepacena0009.invoicetracker.ui.format

import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The app tracks one currency, so amounts always use Philippine formatting: ₱2,500.00. */
private val PhilippinesEnglish: Locale = Locale.Builder().setLanguage("en").setRegion("PH").build()

// NumberFormat is not thread-safe; one instance per thread avoids re-creating it for every row.
private val pesoFormat = ThreadLocal.withInitial { NumberFormat.getCurrencyInstance(PhilippinesEnglish) }

/** Formats exact centavos for display. Only called after the value has been stored or validated. */
fun formatPesos(centavos: Long): String = pesoFormat.get()!!.format(BigDecimal.valueOf(centavos, 2))

/** A calendar date in the device's own language and order, e.g. "Jan 15, 2027". */
fun formatDate(date: LocalDate, locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)

/** The calendar day a payment was recorded, in the device's time zone. */
fun paidOnDate(paidAt: Instant, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    paidAt.atZone(zone).toLocalDate()
