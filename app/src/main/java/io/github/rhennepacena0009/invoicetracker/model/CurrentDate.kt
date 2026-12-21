package io.github.rhennepacena0009.invoicetracker.model

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/**
 * Today's date where the user is, and the new date at each midnight while collected. Screens stop
 * collecting in the background, so returning to the app also picks up a new day or time zone.
 */
fun currentDateFlow(clock: Clock, zone: () -> ZoneId = ZoneId::systemDefault): Flow<LocalDate> = flow {
    while (true) {
        val now = clock.instant().atZone(zone())
        emit(now.toLocalDate())
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        delay(Duration.between(now, midnight).toMillis().coerceAtLeast(1))
    }
}.distinctUntilChanged()
