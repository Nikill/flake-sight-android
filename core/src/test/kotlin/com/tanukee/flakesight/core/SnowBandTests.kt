package com.tanukee.flakesight.core

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Port of `SnowBandTests.swift`: the map's snow scale. Titles and sentences are
 * built in the app, so their tests check the bounds and totals they read.
 * Keep the two files in step.
 */
class SnowBandTests {
    private val totals = SnowTotals(
        mapOf("dry" to SnowTotals.Entry(recent = 0.4, forecast = 0.0), "snowy" to SnowTotals.Entry(recent = 12.3, forecast = 49.5)),
        Instant.now(),
    )

    // Steps

    @ParameterizedTest
    @CsvSource(
        "0.0, NONE", "0.4, NONE", "0.5, LIGHT", "9.4, LIGHT", "9.5, MODERATE", "29.4, MODERATE",
        "29.5, HEAVY", "49.4, HEAVY", "49.5, DEEP", "50, DEEP", "180, DEEP", "-1, NONE",
    )
    fun stepFollowsTheWholeCentimetreShown(centimetres: Double, band: SnowBand) {
        assertEquals(band, SnowBand.of(centimetres))
    }

    /** A pin with no figure is grey, and every figure shown sits in a coloured step. */
    @Test
    fun stepAgreesWithTheLabel() {
        for (tenths in 0..600) {
            val centimetres = tenths / 10.0
            assertEquals(DailyForecast.centimetres(centimetres) == null, SnowBand.of(centimetres) == SnowBand.NONE, "$centimetres cm")
        }
    }

    @Test
    fun stepsAreOrdered() {
        assertEquals(SnowBand.entries.sorted(), SnowBand.entries)
        assertTrue(SnowBand.NONE < SnowBand.DEEP)
    }

    /**
     * "0", "1-9", "10-29", "30-49", "50+" and "Under 1 cm" ... "50 cm or more" in the app;
     * "0", "1-49", "50-99", "100-199", "200+" on the depth scale. `titlesReadInEnglish` is the app's strings.
     */
    @Test
    fun shortTitlesCoverEveryWholeCentimetre() {
        assertEquals(listOf(0, 1, 10, 30, 50), SnowBand.entries.map { it.lowerBound() })
        assertEquals(listOf(0, 9, 29, 49, null), SnowBand.entries.map { it.upperBound() })
        assertEquals(listOf(0, 1, 50, 100, 200), SnowBand.entries.map { it.lowerBound(SnowBand.Scale.DEPTH) })
        assertEquals(listOf(0, 49, 99, 199, null), SnowBand.entries.map { it.upperBound(SnowBand.Scale.DEPTH) })
    }

    // Depth scale

    @ParameterizedTest
    @CsvSource("0.0, NONE", "5, LIGHT", "45, LIGHT", "50, MODERATE", "95, MODERATE", "100, HEAVY", "195, HEAVY", "200, DEEP", "400, DEEP")
    fun depthStepsRunToMetres(centimetres: Double, band: SnowBand) {
        assertEquals(band, SnowBand.of(centimetres, SnowBand.Scale.DEPTH))
    }

    // Map layers

    /** Stored by the map: the raw values must not change, and the two totals keep those [SnowTotals.Kind] stored before. */
    @Test
    fun layerRawValuesAreStableAndReadTheStoredTotals() {
        assertEquals(listOf("forecast", "recent", "depth", "weather"), SnowMapLayer.entries.map { it.rawValue })
        for (kind in SnowTotals.Kind.entries) assertEquals(kind, SnowMapLayer.fromRawValue(kind.rawValue)?.totalsKind)
        assertNull(SnowMapLayer.DEPTH.totalsKind)
        assertNull(SnowMapLayer.WEATHER.totalsKind)
    }

    /** The weather rides on the totals request; only the depth comes from the bulletin. */
    @Test
    fun everyLayerButTheDepthReadsTheTotals() {
        assertEquals(listOf(SnowMapLayer.FORECAST, SnowMapLayer.RECENT, SnowMapLayer.WEATHER), SnowMapLayer.entries.filter { it.readsSnowTotals })
    }

    /** The legend descriptions ("Next 5 days", "Off-piste, at the summit") are the app's strings. */
    @Test
    fun layersPickTheirScaleAndLegend() {
        assertEquals(SnowBand.Scale.FALL, SnowMapLayer.FORECAST.scale)
        assertEquals(SnowBand.Scale.FALL, SnowMapLayer.RECENT.scale)
        assertEquals(SnowBand.Scale.DEPTH, SnowMapLayer.DEPTH.scale)
        assertNull(SnowMapLayer.WEATHER.scale)
    }

    // Totals

    @Test
    fun bandIsNilForAResortNotFetched() {
        assertNull(totals.band(SnowTotals.Kind.FORECAST, "missing"))
        assertEquals(SnowBand.NONE, totals.band(SnowTotals.Kind.RECENT, "dry"))
        assertEquals(SnowBand.MODERATE, totals.band(SnowTotals.Kind.RECENT, "snowy"))
        assertEquals(SnowBand.DEEP, totals.band(SnowTotals.Kind.FORECAST, "snowy"))
    }

    @Test
    fun periodsNameTheirDays() {
        assertEquals(7, SnowTotals.Kind.RECENT.dayCount)
        assertEquals(5, SnowTotals.Kind.FORECAST.dayCount)
    }

    /** Stored by the map: the raw values must not change. */
    @Test
    fun kindRawValuesAreStable() {
        assertEquals(listOf("recent", "forecast"), SnowTotals.Kind.entries.map { it.rawValue })
    }
}
