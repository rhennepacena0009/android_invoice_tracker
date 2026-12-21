package io.github.rhennepacena0009.invoicetracker.model

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class CurrentDateTest {

    @Test
    fun `the date is the user's own, and moves on at their midnight`() = runTest {
        val start = Instant.parse("2027-01-14T15:30:00Z") // 23:30 on Jan 14 in Manila
        val clock = object : Clock() {
            override fun instant(): Instant = start.plusMillis(currentTime)
            override fun getZone(): ZoneId = ZoneId.of("UTC")
            override fun withZone(zone: ZoneId): Clock = this
        }

        val dates = currentDateFlow(clock, zone = { ZoneId.of("Asia/Manila") }).take(2).toList()

        assertEquals(listOf(LocalDate.of(2027, 1, 14), LocalDate.of(2027, 1, 15)), dates)
        assertEquals(30 * 60 * 1_000L, currentTime) // changed at midnight, not before or after
    }
}
