package com.tanukee.flakesight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Port of `PrecipitationRadarTests.swift`. */
class PrecipitationRadarTests {
    @Test
    fun framesTheGivenPosition() {
        assertEquals("https://www.windy.com/?radar,45.923,6.869,9", PrecipitationRadar.webURL(45.92345, 6.8694))
    }

    @Test
    fun keepsTheSignOfWesternLongitudes() {
        assertEquals("https://www.windy.com/?radar,39.606,-106.355,9", PrecipitationRadar.webURL(39.6061, -106.3551))
    }

    @Test
    fun everyResortGetsARadarThatOpensInTheApp() {
        for (resort in ResortRepository.bundled().resorts) {
            assertTrue(InAppBrowser.opens(PrecipitationRadar.webURL(resort)), resort.id)
        }
    }
}
