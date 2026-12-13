package com.tanukee.flakesight.core

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * When the webcam widget downloads its image again. Port of `WidgetReloadSchedule`.
 *
 * Each reload wakes the radio for the provider's page and the image, so the pace
 * is a battery choice. By day an image an hour is enough to see how the weather
 * turns, though the cameras publish about every ten minutes. At night the
 * cameras only show darkness, so the widget keeps its last evening image, with
 * its capture time, until the morning.
 */
object WidgetReloadSchedule {
    /** Between two reloads that succeeded. */
    val INTERVAL: Duration = Duration.ofHours(1)

    /** After a failed download, sooner than [INTERVAL]. */
    val RETRY_INTERVAL: Duration = Duration.ofMinutes(15)

    /** Hour, in the resort's time zone, from which no reload is scheduled. */
    const val NIGHT_START_HOUR = 21

    /** Hour, in the resort's time zone, of the first reload of the day. */
    const val MORNING_HOUR = 6

    /** Whether [instant] falls in the night of [zone], when the widget keeps its last image. */
    fun isNight(instant: Instant, zone: ZoneId): Boolean {
        val hour = instant.atZone(zone).hour
        return hour >= NIGHT_START_HOUR || hour < MORNING_HOUR
    }

    /** [interval] after [now], or, when that falls at night in [zone], the next morning at [MORNING_HOUR]. */
    fun nextReload(now: Instant, interval: Duration, zone: ZoneId): Instant {
        val candidate = now.plus(interval)
        if (!isNight(candidate, zone)) return candidate
        // The next morning hour after a night time is the end of that night.
        val local = candidate.atZone(zone)
        val day = if (local.hour >= NIGHT_START_HOUR) local.toLocalDate().plusDays(1) else local.toLocalDate()
        return ZonedDateTime.of(day, LocalTime.of(MORNING_HOUR, 0), zone).toInstant()
    }
}
