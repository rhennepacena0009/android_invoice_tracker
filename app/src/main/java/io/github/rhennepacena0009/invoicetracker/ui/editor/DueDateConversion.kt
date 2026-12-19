package io.github.rhennepacena0009.invoicetracker.ui.editor

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// The Material DatePicker works in UTC milliseconds at midnight. Converting those with the
// device's time zone would shift the date by a day west of UTC, so convert in UTC on both ways.

internal fun pickerMillisToDate(utcMillis: Long): LocalDate =
    Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

internal fun LocalDate.toPickerMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
