package com.tanukee.flakesight.core

import java.time.Instant
import java.time.LocalDate

/**
 * How much snow fell lately and how much is coming, per resort, at the level
 * the resort list ranks by ([Resort.snowRankingLevel]). Drives the snow sorts
 * of the resort list. Port of `SnowTotals` in SkiPatrolKit; sentences are the app's.
 */
data class SnowTotals(val entries: Map<String, Entry>, val fetchedAt: Instant) {
    /** Which of the two totals a sort reads. [rawValue] matches iOS. */
    enum class Kind(val rawValue: String, val dayCount: Int) {
        /** The days before today. */
        RECENT("recent", ForecastService.SNOW_RANKING_PAST_DAYS),

        /** Today and the following days. */
        FORECAST("forecast", ForecastService.DAY_COUNT),
    }

    /**
     * One resort's totals, in centimetres, and the sky there now, which rides on
     * the same request ([ForecastService.snowTotals]); `null` when Open-Meteo sent
     * no current weather code: the totals still count. [days] holds every day of
     * the answer, the past ones then today and the forecast, for the list's top
     * resort banner ([TopResort]); empty when the dates could not be read.
     */
    data class Entry(
        val recent: Double,
        val forecast: Double,
        val current: CurrentWeather? = null,
        val days: List<Day> = emptyList(),
    ) {
        operator fun get(kind: Kind): Double = when (kind) {
            Kind.RECENT -> recent
            Kind.FORECAST -> forecast
        }
    }

    /**
     * One day at the resort's [snowRankingLevel]: its date at the resort, its
     * snowfall in centimetres and its sky, `null` when Open-Meteo sent no daily
     * weather code.
     */
    data class Day(val date: LocalDate, val snowfall: Double, val condition: WeatherCondition?)

    /** Centimetres for the resort, or `null` when it was not fetched. */
    fun amount(kind: Kind, resortID: String): Double? = entries[resortID]?.get(kind)

    /** Whole centimetres for one or more, otherwise `null` so a row never shows "0 cm". */
    fun centimetres(kind: Kind, resortID: String): Int? = amount(kind, resortID)?.let(DailyForecast::centimetres)

    /** The step of the map's scale for the resort, or `null` when it was not fetched. */
    fun band(kind: Kind, resortID: String): SnowBand? = amount(kind, resortID)?.let { SnowBand.of(it) }

    /** The sky at the resort now, for the map's Weather Now layer, or `null` when it was not fetched. */
    fun currentWeather(resortID: String): CurrentWeather? = entries[resortID]?.current
}

/**
 * The step of the map's snow scale an amount falls in. The fall scale serves
 * both the recent and the forecast totals, so the legend stays put when the map
 * switches between them; the depth scale serves the snow on the ground, which
 * runs to metres. Both share the five steps. Port of `SnowBand`; the colours
 * are the app's.
 */
enum class SnowBand {
    /** Under a centimetre: what the rows and pins show as no snow. */
    NONE,
    LIGHT,
    MODERATE,
    HEAVY,
    DEEP;

    /** What the amount measures, which sets where each step starts. */
    enum class Scale(internal val lowerBounds: List<Int>) {
        /** Snow falling over a few days ([SnowTotals]). */
        FALL(listOf(0, DailyForecast.SNOW_THRESHOLD, 10, 30, 50)),

        /** Snow on the ground ([SnowDepthReading]). */
        DEPTH(listOf(0, 1, 50, 100, 200)),
    }

    /** The first whole centimetre of the step. */
    fun lowerBound(scale: Scale = Scale.FALL): Int = scale.lowerBounds[ordinal]

    /** The last whole centimetre of the step, `null` for the top one. */
    fun upperBound(scale: Scale = Scale.FALL): Int? = scale.lowerBounds.getOrNull(ordinal + 1)?.minus(1)

    companion object {
        /** The step for an amount, judged on the whole centimetre shown, so a pin reading "10 cm" is never coloured as "1 to 9 cm". */
        fun of(centimetres: Double, scale: Scale = Scale.FALL): SnowBand {
            val shown = DailyForecast.wholeNumber(kotlin.math.max(centimetres, 0.0))
            return entries[scale.lowerBounds.indexOfLast { shown >= it }.coerceAtLeast(0)]
        }
    }
}

/**
 * Where the snow sorts measure: the summit when catalogued, else the village,
 * else the resort centre. Villages often get rain when the top gets snow.
 */
val Resort.snowRankingLevel: ForecastLevel get() = forecastLevels[0]

/**
 * How the resort list is ordered, remembered between launches under
 * [rawValue], the iOS value. Port of `ResortSortOrder`.
 */
enum class ResortSortOrder(val rawValue: String) {
    /** Alphabetically. */
    NAME("name"),

    /** Nearest first, once the user is located. */
    DISTANCE("distance"),

    /** Most snow expected over the forecast days first. */
    FORECAST_SNOW("forecastSnow"),

    /** Most snow fallen over the last days first. */
    RECENT_SNOW("recentSnow");

    /** The snow total this order ranks by, or `null` for the others. */
    val snowKind: SnowTotals.Kind?
        get() = when (this) {
            NAME, DISTANCE -> null
            FORECAST_SNOW -> SnowTotals.Kind.FORECAST
            RECENT_SNOW -> SnowTotals.Kind.RECENT
        }

    companion object {
        /** The stored order, or [NAME] for one this version does not know. */
        fun fromRawValue(raw: String?): ResortSortOrder = entries.firstOrNull { it.rawValue == raw } ?: NAME
    }
}

/**
 * The sky at a resort right now, for the map's Weather Now layer: the condition
 * Open-Meteo reports for the current quarter hour at the resort's
 * [snowRankingLevel], and whether the sun is up there, so a clear night shows a
 * moon rather than a sun. Port of `CurrentWeather`; the pictograms and the
 * sentence are the app's.
 */
data class CurrentWeather(val condition: WeatherCondition, val isDay: Boolean) {
    companion object {
        /** From Open-Meteo's `current` block; `null` without a weather code. A missing `is_day` reads as day. */
        fun of(wmoCode: Int?, isDay: Int?): CurrentWeather? =
            wmoCode?.let { CurrentWeather(WeatherCondition.fromWmoCode(it), isDay != 0) }
    }
}

/**
 * What the map's layer paints on each resort: one of the two snow totals, the
 * snow on the ground at the summit from the avalanche bulletin, or the sky there
 * right now. [rawValue] is stored under the iOS key; the two totals keep the raw
 * values [SnowTotals.Kind] stored before. Port of `SnowMapLayer`; the legend's
 * words are the app's.
 */
enum class SnowMapLayer(val rawValue: String) {
    FORECAST("forecast"),
    RECENT("recent"),
    DEPTH("depth"),
    WEATHER("weather");

    /** The total the layer reads, `null` for the depth and the weather. */
    val totalsKind: SnowTotals.Kind?
        get() = when (this) {
            FORECAST -> SnowTotals.Kind.FORECAST
            RECENT -> SnowTotals.Kind.RECENT
            DEPTH, WEATHER -> null
        }

    /** Whether the layer needs [ForecastService.snowTotals]: the two totals and the weather, which rides on the same request. */
    val readsSnowTotals: Boolean get() = this != DEPTH

    /** The scale the layer's colours follow, `null` for the weather, drawn as pictograms. */
    val scale: SnowBand.Scale?
        get() = when (this) {
            FORECAST, RECENT -> SnowBand.Scale.FALL
            DEPTH -> SnowBand.Scale.DEPTH
            WEATHER -> null
        }

    companion object {
        fun fromRawValue(raw: String?): SnowMapLayer? = entries.firstOrNull { it.rawValue == raw }
    }
}
