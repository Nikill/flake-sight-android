package com.tanukee.flakesight.core

import java.util.Locale
import kotlin.math.floor

/**
 * The unit wind speeds are shown in, chosen in About and stored under
 * [STORAGE_KEY] with [rawValue], the iOS values. Speeds are kept in km/h
 * everywhere else, thresholds included, and converted only when written.
 * Port of `WindSpeedUnit`; the formatted label is the app's.
 */
enum class WindSpeedUnit(val rawValue: String) {
    KILOMETERS_PER_HOUR("kilometersPerHour"),
    METERS_PER_SECOND("metersPerSecond");

    /** "km/h" or "m/s", the same in every language of the app. */
    val symbol: String
        get() = when (this) {
            KILOMETERS_PER_HOUR -> "km/h"
            METERS_PER_SECOND -> "m/s"
        }

    /** A speed given in km/h, in this unit, to the nearest whole number. */
    fun value(fromKilometersPerHour: Double): Int {
        val speed = when (this) {
            KILOMETERS_PER_HOUR -> fromKilometersPerHour
            METERS_PER_SECOND -> fromKilometersPerHour / 3.6
        }
        // Half away from zero, as Swift's `rounded()`.
        return if (speed < 0) -floor(-speed + 0.5).toInt() else floor(speed + 0.5).toInt()
    }

    companion object {
        /** The preferences key, the iOS one. */
        const val STORAGE_KEY = "windSpeedUnit"

        /** The unit until the user picks one: m/s in Japan, where forecasts give it, km/h elsewhere. */
        fun defaultUnit(locale: Locale = Locale.getDefault()): WindSpeedUnit =
            if (locale.country == "JP") METERS_PER_SECOND else KILOMETERS_PER_HOUR

        /** The stored unit, or the [defaultUnit] for none or one this version does not know. */
        fun fromStored(raw: String?, locale: Locale = Locale.getDefault()): WindSpeedUnit =
            entries.firstOrNull { it.rawValue == raw } ?: defaultUnit(locale)
    }
}
