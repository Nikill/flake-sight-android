package com.tanukee.flakesight.core

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/** Port of `WindSpeedUnitTests.swift`; `labelsCarryTheUnit` checks the symbol and value the app formats. */
class WindSpeedUnitTests {
    @Test
    fun japanStartsInMetresPerSecond() {
        assertEquals(WindSpeedUnit.METERS_PER_SECOND, WindSpeedUnit.defaultUnit(Locale.forLanguageTag("ja-JP")))
        assertEquals(WindSpeedUnit.METERS_PER_SECOND, WindSpeedUnit.defaultUnit(Locale.forLanguageTag("en-JP")))
        assertEquals(WindSpeedUnit.KILOMETERS_PER_HOUR, WindSpeedUnit.defaultUnit(Locale.forLanguageTag("fr-FR")))
        assertEquals(WindSpeedUnit.KILOMETERS_PER_HOUR, WindSpeedUnit.defaultUnit(Locale.forLanguageTag("ja-FR")))
    }

    @Test
    fun speedsAreConvertedAndRounded() {
        assertEquals(68, WindSpeedUnit.KILOMETERS_PER_HOUR.value(67.6))
        assertEquals(19, WindSpeedUnit.METERS_PER_SECOND.value(67.6))
        assertEquals(17, WindSpeedUnit.METERS_PER_SECOND.value(60.0))
        assertEquals(0, WindSpeedUnit.METERS_PER_SECOND.value(0.0))
    }

    @Test
    fun labelsCarryTheUnit() {
        assertEquals("km/h", WindSpeedUnit.KILOMETERS_PER_HOUR.symbol)
        assertEquals("m/s", WindSpeedUnit.METERS_PER_SECOND.symbol)
    }

    /** Stored on the device: renaming one would lose the choice. */
    @Test
    fun storedValuesAreStable() {
        assertEquals(listOf("kilometersPerHour", "metersPerSecond"), WindSpeedUnit.entries.map { it.rawValue })
        assertEquals(WindSpeedUnit.METERS_PER_SECOND, WindSpeedUnit.fromStored("metersPerSecond", Locale.FRANCE))
        assertEquals(WindSpeedUnit.KILOMETERS_PER_HOUR, WindSpeedUnit.fromStored("knots", Locale.FRANCE))
    }
}
