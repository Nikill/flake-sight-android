package com.tanukee.flakesight.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/**
 * One massif's snow cover day by day since 1 November, as the avalanche
 * bulletins gave it: the file the tanukee.com website keeps next to
 * [SnowDepthReport], one per massif, for the advanced weather's 30-day and
 * season charts. Port of `SnowDepthHistory` (iOS #122).
 *
 * Data: Météo-France, Licence Ouverte 2.0.
 */
@Serializable
data class SnowDepthHistory(
    val version: Int = 1,
    /** The bulletin's massif number, as [Resort.avalancheMassif]. */
    val massif: Int,
    /** Oldest first. A day the bulletins skipped is missing. */
    val days: List<SnowDepthReport.Snapshot>,
) {
    companion object {
        fun url(massif: Int): String = "https://tanukee.com/flake-sight/snow-depth-history/$massif.json"
    }
}

/**
 * The snow on the ground at a resort's summit and village over a period, from
 * the avalanche bulletins, for the advanced weather's chart. Without it (no
 * massif, no file), the screen draws Open-Meteo's estimate from [PastSnowfall]
 * instead. Port of `SnowDepthTrend`; the sentences are the app's.
 */
data class SnowDepthTrend(
    /** The day the last bulletin describes, in French time. */
    val lastDay: LocalDate,
    /** Summit then village; a level without a figure is left out. */
    val levels: List<Level>,
) {
    /** One day's depth, rounded to 5 cm. */
    data class Point(val date: LocalDate, val centimetres: Int)

    data class Level(val level: ForecastLevel, val points: List<Point>) {
        val latest: Point? get() = points.lastOrNull()

        /** The deepest day, the earliest of equal ones. */
        val maximum: Point? get() = points.fold(null as Point?) { best, point -> if (best == null || point.centimetres > best.centimetres) point else best }

        /** Whether the last day is the deepest: "105 cm on 5 Dec, the highest". */
        val endsAtItsHighest: Boolean get() = latest != null && maximum != null && maximum!!.centimetres <= latest!!.centimetres
    }

    companion object {
        /** The days to draw need at least this many points on one level. */
        internal const val MINIMUM_POINTS = 2

        /**
         * The trend over [period] at the resort's levels, `null` for
         * [SnowfallPeriod.LAST_WEEK] (the bulletin's own week is drawn elsewhere), for
         * a resort without a massif, and when the history holds fewer than two of the
         * period's days.
         */
        fun make(period: SnowfallPeriod, resort: Resort, history: SnowDepthHistory?, now: Instant = Instant.now()): SnowDepthTrend? {
            if (period == SnowfallPeriod.LAST_WEEK || history == null || history.massif != resort.avalancheMassif) return null
            val first = period.firstDay(now, SnowDepthReport.ZONE) ?: return null
            return fromBulletins(history, resort.forecastLevels, first)
        }

        /** Each day's depth read at the levels' altitudes, as the resort screen reads the latest bulletin. */
        internal fun fromBulletins(history: SnowDepthHistory, levels: List<ForecastLevel>, first: LocalDate): SnowDepthTrend? {
            val days = history.days.mapNotNull { day -> day.observationDate?.let { it to day } }.filter { it.first >= first }
            val lastDay = days.lastOrNull()?.first ?: return null
            val trendLevels = levels.mapNotNull { level ->
                val altitude = level.altitude ?: return@mapNotNull null
                val points = days.mapNotNull { (date, snapshot) -> snapshot.depth(altitude)?.let { Point(date, it.centimetres) } }
                if (points.isEmpty()) null else Level(level, points)
            }
            if (trendLevels.none { it.points.size >= MINIMUM_POINTS }) return null
            return SnowDepthTrend(lastDay, trendLevels)
        }
    }
}

/**
 * Downloads a massif's [SnowDepthHistory] when the advanced weather asks for a
 * longer period, and keeps it in memory until the day changes in French time:
 * the website adds a day each afternoon. Port of `SnowDepthHistoryService`.
 */
class SnowDepthHistoryService(
    private val http: HttpClient = UrlConnectionHttpClient,
    private val url: (Int) -> String = SnowDepthHistory::url,
    private val now: () -> Instant = Instant::now,
) {
    private val cache = ConcurrentHashMap<Int, Pair<SnowDepthHistory, Instant>>()

    /** The history fetched today, if any. */
    fun cachedHistory(massif: Int): SnowDepthHistory? {
        val (history, fetchedAt) = cache[massif] ?: return null
        val zone = SnowDepthReport.ZONE
        return history.takeIf { fetchedAt.atZone(zone).toLocalDate() == now().atZone(zone).toLocalDate() }
    }

    suspend fun history(massif: Int): SnowDepthHistory {
        cachedHistory(massif)?.let { return it }
        val fetchedAt = now()
        val response = withContext(Dispatchers.IO) { http.get(url(massif), useCaches = false) }
        if (response.statusCode !in 200..299) throw IOException("HTTP ${response.statusCode}")
        val history = SnowDepthReport.json.decodeFromString<SnowDepthHistory>(response.body.decodeToString())
        if (history.massif != massif) throw IOException("History of massif ${history.massif}, not $massif")
        cache[massif] = history to fetchedAt
        return history
    }
}
