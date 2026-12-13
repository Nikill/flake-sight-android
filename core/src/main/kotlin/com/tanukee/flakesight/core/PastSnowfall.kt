package com.tanukee.flakesight.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor

/**
 * How far back the advanced weather screen adds up the snow that fell: the last
 * week (from the daily forecast), the last month, or the season so far (both
 * from [PastSnowfall]). Every period ends yesterday, in the resort's time zone:
 * today is still falling. Port of `SnowfallPeriod`.
 */
enum class SnowfallPeriod {
    LAST_WEEK,
    LAST_MONTH,
    SEASON;

    /** The first day the period counts, in the resort's time zone, or `null` for [SEASON] out of season. */
    fun firstDay(now: Instant, zone: ZoneId): LocalDate? {
        val today = now.atZone(zone).toLocalDate()
        return when (this) {
            LAST_WEEK -> today.minusDays(ForecastService.SNOW_RANKING_PAST_DAYS.toLong())
            LAST_MONTH -> today.minusDays(LAST_MONTH_DAYS.toLong())
            SEASON -> seasonStart(now, zone)
        }
    }

    companion object {
        /** Days before today in [LAST_MONTH]. */
        const val LAST_MONTH_DAYS = 30

        /**
         * The season counts from 1 November, for every resort: the snow that
         * builds the base falls before the lifts open.
         */
        internal const val SEASON_START_MONTH = 11

        /** The last month of a season. From May to October [SEASON] is not offered. */
        internal const val SEASON_END_MONTH = 4

        /** The periods to offer on [now]'s day: [SEASON] only from November to April. */
        fun available(now: Instant, zone: ZoneId): List<SnowfallPeriod> =
            if (seasonStart(now, zone) == null) listOf(LAST_WEEK, LAST_MONTH) else entries

        /** The 1 November that started the current winter, or `null` from May to October. */
        fun seasonStart(now: Instant, zone: ZoneId): LocalDate? {
            val today = now.atZone(zone).toLocalDate()
            val startYear = when {
                today.monthValue >= SEASON_START_MONTH -> today.year
                today.monthValue <= SEASON_END_MONTH -> today.year - 1
                else -> return null
            }
            return LocalDate.of(startYear, SEASON_START_MONTH, 1)
        }

        /**
         * The days one [PastSnowfall] request covers so that every period but
         * [LAST_WEEK] can be read from it: from the earliest first day to yesterday.
         */
        fun pastSnowfallDays(now: Instant, zone: ZoneId): ClosedRange<LocalDate>? {
            val yesterday = now.atZone(zone).toLocalDate().minusDays(1)
            val first = available(now, zone).filter { it != LAST_WEEK }.mapNotNull { it.firstDay(now, zone) }.minOrNull()
                ?: return null
            return if (first <= yesterday) first..yesterday else null
        }
    }
}

/**
 * The snow that fell at each level of a resort, day by day, over the last month
 * and the season so far, and the snow on the ground each of those days: what the
 * advanced weather screen adds up and draws when asked for more than the last
 * week. Fetched once a day, only when asked for, from Open-Meteo's historical
 * forecast. The depth is the model's, not a measurement, so every screen calls it
 * an estimate. Port of `PastSnowfall`; the sentences are the app's.
 */
data class PastSnowfall(val resortID: String, val levels: List<Level>, val fetchedAt: Instant) {
    /** The days at one level, earliest first. */
    data class Level(val level: ForecastLevel, val days: List<Day>)

    data class Day(
        val date: LocalDate,
        /** Centimetres. */
        val snowfall: Double,
        /** The model's snow on the ground, the mean of the day's hours in centimetres; `null` when unknown. */
        val snowDepth: Double? = null,
    )

    /** One point of the depth chart. */
    data class DepthPoint(val date: LocalDate, val centimetres: Double)

    /** What the depth sentence says about the top level, rounded to [DEPTH_STEP] centimetres. */
    sealed interface DepthSummary {
        val level: ForecastLevel

        /** "Little or no snow at the summit yesterday." */
        data class LittleOrNone(override val level: ForecastLevel) : DepthSummary

        /** "About 50 cm on the ground at the summit yesterday." */
        data class Steady(override val level: ForecastLevel, val centimetres: Int) : DepthSummary

        /** "About 115 cm on the ground at the summit yesterday, +30 cm in the last 30 days." */
        data class Changed(override val level: ForecastLevel, val centimetres: Int, val change: Int) : DepthSummary
    }

    /** Centimetres at [level] from the period's first day to yesterday, or `null` when a day is missing. */
    fun total(period: SnowfallPeriod, level: Level, now: Instant, zone: ZoneId): Double? {
        val today = now.atZone(zone).toLocalDate()
        val first = period.firstDay(now, zone) ?: return null
        val expected = ChronoUnit.DAYS.between(first, today)
        val days = level.days.filter { it.date >= first && it.date < today }
        if (days.size.toLong() != expected) return null
        return days.sumOf { it.snowfall }
    }

    /**
     * Each level's total over [period] in whole centimetres (`null` for under
     * one), for "In the last 30 days: 61 cm at the summit, none in the village."
     * `null` when a level lacks its total, and for [SnowfallPeriod.LAST_WEEK],
     * which the daily forecast already says.
     */
    fun totals(period: SnowfallPeriod, now: Instant, zone: ZoneId): List<Pair<ForecastLevel, Int?>>? {
        if (period == SnowfallPeriod.LAST_WEEK || levels.isEmpty()) return null
        val totals = levels.map { it.level to total(period, it, now, zone) }
        if (totals.any { it.second == null }) return null
        return totals.map { (level, total) -> level to DailyForecast.centimetres(total!!) }
    }

    /** The snow on the ground at [level] each day of [period] that has a figure, from its first day to yesterday. */
    fun depths(period: SnowfallPeriod, level: Level, now: Instant, zone: ZoneId): List<DepthPoint> {
        val today = now.atZone(zone).toLocalDate()
        val first = period.firstDay(now, zone) ?: return emptyList()
        return level.days
            .filter { it.date >= first && it.date < today }
            .mapNotNull { day -> day.snowDepth?.let { DepthPoint(day.date, it) } }
    }

    /** Whether any level has enough depths over [period] to draw. */
    fun hasDepths(period: SnowfallPeriod, now: Instant, zone: ZoneId): Boolean =
        levels.any { depths(period, it, now, zone).size >= MINIMUM_DEPTH_POINTS }

    /**
     * The top level's depth on the period's last day and how it changed since its
     * first, rounded to 5 cm. Without a change worth 5 cm, [DepthSummary.Steady];
     * under 5 cm on the ground, [DepthSummary.LittleOrNone]. `null` for
     * [SnowfallPeriod.LAST_WEEK] and when the top level has too few depths.
     */
    fun depthSummary(period: SnowfallPeriod, now: Instant, zone: ZoneId): DepthSummary? {
        if (period == SnowfallPeriod.LAST_WEEK) return null
        val level = levels.firstOrNull() ?: return null
        val points = depths(period, level, now, zone)
        if (points.size < MINIMUM_DEPTH_POINTS) return null
        val depth = roundedDepth(points.last().centimetres)
        if (depth < DEPTH_STEP) return DepthSummary.LittleOrNone(level.level)
        val change = depth - roundedDepth(points.first().centimetres)
        if (abs(change) < DEPTH_STEP) return DepthSummary.Steady(level.level, depth)
        return DepthSummary.Changed(level.level, depth, change)
    }

    companion object {
        /** Below this many points a level's depth is not drawn: a line needs a few days to say anything. */
        const val MINIMUM_DEPTH_POINTS = 2

        /** The depths in sentences are rounded to this many centimetres. */
        internal const val DEPTH_STEP = 5

        /** Rounded half up, as Swift's `rounded()` for the positive depths. */
        internal fun roundedDepth(centimetres: Double): Int = (floor(centimetres / DEPTH_STEP + 0.5) * DEPTH_STEP).toInt()
    }
}
