package com.tanukee.flakesight.core

import java.time.Instant

/**
 * The resort the banner over the resort list puts forward: the nearest one
 * where fresh snow fell over the last few days and the sun is out on the day
 * the user would go. Worked out on the device from the snow totals the list
 * already loads ([SnowTotals]), at each resort's [snowRankingLevel]; the user's
 * position never leaves the device. Port of `TopResort`; the banner's words are
 * the app's.
 */
data class TopResort(
    val resort: Resort,
    /** Centimetres fallen over the [FRESH_SNOW_DAYS] days before [day]. For tomorrow, today's forecast is one of them. */
    val freshSnow: Double,
    val day: Day,
    /** Clear or partly cloudy. */
    val condition: WeatherCondition,
    /** Metres as the crow flies from the user. */
    val distance: Double,
) {
    /** The day the banner speaks of. */
    enum class Day {
        TODAY,

        /** From [TOMORROW_FROM_HOUR] at the resort, the day is nearly over. */
        TOMORROW,
    }

    /** [freshSnow] in whole centimetres, as the banner shows it: "+25 cm in 4 days". */
    val freshSnowCentimetres: Int get() = DailyForecast.wholeNumber(freshSnow)

    companion object {
        /** How many days before the day spoken of count as fresh snow. */
        const val FRESH_SNOW_DAYS = 4

        /** Centimetres those days must add up to, rounded. */
        const val MINIMUM_FRESH_SNOW = 10

        /** From this hour at the resort, the banner speaks of tomorrow. */
        const val TOMORROW_FROM_HOUR = 15

        /** The preferences key of the farthest distance, in kilometres, a resort may be from the user to be put forward, chosen in About. The iOS key. */
        const val RADIUS_KEY = "topResortRadius"

        /** The distances offered, in kilometres. */
        val radiusOptions: List<Int> = listOf(100, 150, 250, 400, 600)

        const val DEFAULT_RADIUS = 250

        /**
         * The nearest of [resorts] to [location], at most [radius] kilometres away, with at least [MINIMUM_FRESH_SNOW]
         * over the [FRESH_SNOW_DAYS] days before the day spoken of and a clear or
         * partly cloudy sky that day, or `null` when none qualifies (or the totals
         * have no days).
         */
        fun pick(
            resorts: List<Resort>,
            totals: SnowTotals,
            location: Coordinate,
            radius: Int = DEFAULT_RADIUS,
            now: Instant = Instant.now(),
        ): TopResort? =
            resorts
                .filter { it.distanceFrom(location) <= radius * 1000.0 }
                .mapNotNull { candidate(it, totals.entries[it.id]?.days.orEmpty(), location, now) }
                .minByOrNull { it.distance }

        internal fun candidate(resort: Resort, days: List<SnowTotals.Day>, location: Coordinate, now: Instant): TopResort? {
            val local = now.atZone(resort.timeZone)
            val day = if (local.hour >= TOMORROW_FROM_HOUR) Day.TOMORROW else Day.TODAY
            val target = local.toLocalDate().plusDays(if (day == Day.TOMORROW) 1 else 0)
            val index = days.indexOfFirst { it.date == target }
            if (index < FRESH_SNOW_DAYS) return null
            val condition = days[index].condition
            if (condition != WeatherCondition.CLEAR && condition != WeatherCondition.PARTLY_CLOUDY) return null
            val freshSnow = days.subList(index - FRESH_SNOW_DAYS, index).sumOf { it.snowfall }
            if (DailyForecast.wholeNumber(freshSnow) < MINIMUM_FRESH_SNOW) return null
            return TopResort(resort, freshSnow, day, condition, resort.distanceFrom(location))
        }
    }
}
