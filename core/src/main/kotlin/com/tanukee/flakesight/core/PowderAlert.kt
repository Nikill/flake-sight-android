package com.tanukee.flakesight.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * What the user asked to be told about: how much snow, over how long, and
 * which favourites to leave out. Kept in the app's preferences, on the device
 * only. Port of `PowderAlertSettings`.
 */
data class PowderAlertSettings(
    val isEnabled: Boolean = false,
    /** Centimetres the window must reach at one level, the summit or the village. */
    val threshold: Int = DEFAULT_THRESHOLD,
    val window: Window = Window.ONE_DAY,
    /**
     * Favourites the user does not want alerts for. Kept as an exclusion list
     * so a new favourite is covered without another trip to the settings.
     */
    val mutedResortIDs: Set<String> = emptySet(),
) {
    /** How long the fall the threshold applies to may last, in whole forecast days. The raw values are stored. */
    enum class Window(val dayCount: Int) {
        /** One forecast day: "24 h". */
        ONE_DAY(1),

        /** Two forecast days in a row: "48 h". */
        TWO_DAYS(2),
        ;

        companion object {
            fun fromRawValue(raw: Int): Window? = entries.firstOrNull { it.dayCount == raw }
        }
    }

    /** The favourites that get alerts, in the order given. */
    fun watchedResortIDs(among: List<String>): List<String> = among.filter { it !in mutedResortIDs }

    companion object {
        /** The thresholds offered, in centimetres. */
        val THRESHOLDS = listOf(10, 20, 30)
        const val DEFAULT_THRESHOLD = 20

        // The iOS user defaults keys, kept for the app's preferences.
        const val IS_ENABLED_KEY = "powderAlertsEnabled"
        const val THRESHOLD_KEY = "powderAlertThreshold"
        const val WINDOW_KEY = "powderAlertWindow"
        const val MUTED_RESORT_IDS_KEY = "powderAlertMutedResorts"

        /** The settings as stored, the defaults for anything missing (`0` for a missing number). */
        fun fromStored(isEnabled: Boolean, threshold: Int, window: Int, mutedResortIDs: Set<String>?) = PowderAlertSettings(
            isEnabled = isEnabled,
            threshold = if (threshold > 0) threshold else DEFAULT_THRESHOLD,
            window = Window.fromRawValue(window) ?: Window.ONE_DAY,
            mutedResortIDs = mutedResortIDs.orEmpty(),
        )
    }
}

/**
 * A snowy spell the forecast announces at a resort: the consecutive days of
 * snow around the window that reached the threshold, at the level that gets
 * the most. Port of `PowderAlert`; the app writes the notification.
 */
data class PowderAlert(
    val resortID: String,
    val resortName: String,
    val level: ForecastLevel,
    /** Centimetres over the whole spell at [level]. */
    val amount: Double,
    val episode: PowderEpisode,
) {
    /** The notification's title: the resort's name. */
    val title: String get() = resortName

    val isSummit: Boolean get() = level is ForecastLevel.Summit

    /** Whole centimetres over the spell, for "+20 cm". */
    val centimetres: Int get() = DailyForecast.wholeNumber(amount)

    /**
     * Days from today to the spell's last day in the resort's time zone: 0 or
     * less says "today", 1 "by tomorrow", more "by Thursday".
     */
    fun daysAhead(now: Instant, zone: ZoneId): Long = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), episode.lastDay)

    companion object {
        /**
         * The forecast's alert for the resort, or `null` when no run of
         * `settings.window` days reaches `settings.threshold` at any level. The
         * level whose best window is snowiest speaks, the summit first when tied.
         */
        fun detect(forecast: ResortForecast, resort: Resort, settings: PowderAlertSettings): PowderAlert? {
            var snowiest: Triple<LevelForecast, Int, Double>? = null
            for (level in forecast.levels) {
                val (start, total) = snowiestWindow(level.days, settings.window.dayCount) ?: continue
                if (total > (snowiest?.third ?: -1.0)) snowiest = Triple(level, start, total)
            }
            val (level, start, total) = snowiest ?: return null
            if (DailyForecast.wholeNumber(total) < settings.threshold) return null

            // Widen the window to every snowy day touching it: one spell, one alert.
            val days = level.days
            var first = start
            var last = minOf(start + settings.window.dayCount, days.size) - 1
            while (first > 0 && days[first - 1].isSnowExpected) first -= 1
            while (last < days.size - 1 && days[last + 1].isSnowExpected) last += 1
            return PowderAlert(
                resortID = resort.id,
                resortName = resort.name,
                level = level.level,
                amount = days.subList(first, last + 1).sumOf { it.snowfall },
                episode = PowderEpisode(days[first].date, days[last].date),
            )
        }

        /** The run of [length] days (fewer when the forecast is shorter) with the most snow, the earliest when tied. */
        internal fun snowiestWindow(days: List<DailyForecast>, length: Int): Pair<Int, Double>? {
            if (days.isEmpty() || length <= 0) return null
            val span = minOf(length, days.size)
            var best: Pair<Int, Double>? = null
            for (start in 0..(days.size - span)) {
                val total = days.subList(start, start + span).sumOf { it.snowfall }
                if (total > (best?.second ?: -1.0)) best = start to total
            }
            return best
        }
    }
}

/** The first and last day of a snowy spell, in the resort's time zone. Port of `PowderEpisode`. */
@Serializable
data class PowderEpisode(
    @Serializable(with = LocalDateSerializer::class) val firstDay: LocalDate,
    @Serializable(with = LocalDateSerializer::class) val lastDay: LocalDate,
) {
    /**
     * Whether the two spells share a day or follow one another without a dry
     * day between them, so the forecast moving a day or growing does not count
     * as a new spell. A dry day between makes it two.
     */
    fun isSameSpell(other: PowderEpisode): Boolean =
        !other.firstDay.isAfter(lastDay.plusDays(1)) && !firstDay.isAfter(other.lastDay.plusDays(1))

    /** Both spells as one, from the earliest day to the latest. */
    internal fun merged(other: PowderEpisode) = PowderEpisode(minOf(firstDay, other.firstDay), maxOf(lastDay, other.lastDay))
}

/**
 * The spells already announced, per resort, so each spell gets one alert
 * however often the forecast is checked. Kept in the app's preferences as
 * JSON. Port of `PowderAlertLog`.
 */
@Serializable
data class PowderAlertLog(val episodes: Map<String, PowderEpisode> = emptyMap()) {
    /** Whether the alert announces a spell not yet announced at its resort. */
    fun isNew(alert: PowderAlert): Boolean = episodes[alert.resortID]?.isSameSpell(alert.episode) != true

    /** Remembers the alert's spell, merged with the one known when it is the same, so a spell the forecast stretches stays one spell. */
    fun recording(alert: PowderAlert): PowderAlertLog {
        val known = episodes[alert.resortID]
        val episode = if (known != null && known.isSameSpell(alert.episode)) known.merged(alert.episode) else alert.episode
        return PowderAlertLog(episodes + (alert.resortID to episode))
    }

    /**
     * Forgets the spells that ended more than two days before [now]. Days are
     * counted from midnight UTC, which an hour or two from the resort's own
     * makes no difference to.
     */
    fun pruned(now: Instant): PowderAlertLog =
        PowderAlertLog(episodes.filterValues { now < it.lastDay.atStartOfDay(ZoneOffset.UTC).toInstant().plus(RETENTION) })

    /**
     * The resorts whose announced spell is not over at [now], for the badge on
     * the resort list: among [favorites] the user still wants alerts for, and
     * none while alerts are off. A spell is over once its last day has passed,
     * in the resort's time zone ([zoneOf]).
     */
    fun activeResortIDs(
        now: Instant,
        settings: PowderAlertSettings,
        favorites: List<String>,
        zoneOf: (String) -> ZoneId = { ZoneId.of("Europe/Paris") },
    ): Set<String> {
        if (!settings.isEnabled) return emptySet()
        return settings.watchedResortIDs(favorites).filter { id ->
            val episode = episodes[id] ?: return@filter false
            now < episode.lastDay.plusDays(1).atStartOfDay(zoneOf(id)).toInstant()
        }.toSet()
    }

    fun encoded(): String = json.encodeToString(serializer(), this)

    companion object {
        const val PREFERENCES_KEY = "powderAlertLog"

        /** How long after its last day a spell is remembered: past that, it is over. */
        private val RETENTION = java.time.Duration.ofDays(2)

        private val json = Json { ignoreUnknownKeys = true }

        /** The log saved as [encoded], empty when there is none or it can't be read. */
        fun decoded(text: String?): PowderAlertLog =
            text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: PowderAlertLog()
    }
}
