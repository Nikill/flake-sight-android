package com.tanukee.flakesight.core

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Port of `WidgetReloadScheduleTests.swift`. */
class WidgetReloadScheduleTests {
    private val paris = ZoneId.of("Europe/Paris")

    private fun date(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Instant =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, paris).toInstant()

    private fun next(after: Instant, interval: Duration = WidgetReloadSchedule.INTERVAL) =
        WidgetReloadSchedule.nextReload(after, interval, paris)

    @Test
    fun reloadsAfterTheIntervalByDay() {
        assertEquals(date(2026, 12, 15, 11), next(date(2026, 12, 15, 10)))
        assertEquals(date(2026, 12, 15, 20, 59), next(date(2026, 12, 15, 19, 59)))
    }

    @Test
    fun waitsForTheMorningAtNight() {
        // The last reload of the evening.
        assertEquals(date(2026, 12, 16, 6), next(date(2026, 12, 15, 20)))
        assertEquals(date(2026, 12, 16, 6), next(date(2026, 12, 15, 20, 30)))
        // A reload asked by the app in the night.
        assertEquals(date(2026, 12, 16, 6), next(date(2026, 12, 15, 23, 10)))
        assertEquals(date(2026, 12, 16, 6), next(date(2026, 12, 16, 2)))
    }

    @Test
    fun resumesAtTheMorningHour() {
        assertEquals(date(2026, 12, 16, 6), next(date(2026, 12, 16, 4, 30)))
        // An hour after 05:30 is already day.
        assertEquals(date(2026, 12, 16, 6, 30), next(date(2026, 12, 16, 5, 30)))
        assertEquals(date(2026, 12, 16, 7), next(date(2026, 12, 16, 6)))
    }

    @Test
    fun retriesWaitForTheMorningToo() {
        assertEquals(date(2026, 12, 16, 6), next(date(2026, 12, 15, 20, 50), WidgetReloadSchedule.RETRY_INTERVAL))
        assertEquals(date(2026, 12, 15, 14, 15), next(date(2026, 12, 15, 14), WidgetReloadSchedule.RETRY_INTERVAL))
    }

    @Test
    fun followsTheResortsTimeZone() {
        // 22:00 in Paris, 16:00 in New York.
        val now = Instant.parse("2026-12-15T21:00:00Z")
        assertEquals(date(2026, 12, 16, 6), next(now))
        assertEquals(now.plus(Duration.ofHours(1)), WidgetReloadSchedule.nextReload(now, WidgetReloadSchedule.INTERVAL, ZoneId.of("America/New_York")))
    }

    @Test
    fun handlesTheClockChanges() {
        // Clocks go back on 25 October 2026 and forward on 28 March 2027.
        assertEquals(date(2026, 10, 25, 6), next(date(2026, 10, 24, 22)))
        assertEquals(date(2027, 3, 28, 6), next(date(2027, 3, 27, 22)))
    }

    /** Android only: the widget asks whether to download now. */
    @Test
    fun theNightRunsFromNineToSix() {
        assertTrue(WidgetReloadSchedule.isNight(date(2026, 12, 15, 21), paris))
        assertTrue(WidgetReloadSchedule.isNight(date(2026, 12, 16, 5, 59), paris))
        assertFalse(WidgetReloadSchedule.isNight(date(2026, 12, 16, 6), paris))
        assertFalse(WidgetReloadSchedule.isNight(date(2026, 12, 15, 20, 59), paris))
    }
}
