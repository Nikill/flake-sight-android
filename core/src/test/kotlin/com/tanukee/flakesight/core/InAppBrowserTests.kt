package com.tanukee.flakesight.core

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Port of `InAppBrowserTests.swift`. */
class InAppBrowserTests {
    @Test
    fun cataloguePagesOpenInTheApp() {
        val resorts = ResortRepository.bundled().resorts
        assertTrue(resorts.isNotEmpty())
        for (resort in resorts) {
            assertTrue(InAppBrowser.opens(resort.websiteURL), resort.websiteURL)
            for (webcam in resort.webcams) assertTrue(InAppBrowser.opens(webcam.sourcePageURL), webcam.sourcePageURL)
        }
    }

    @Test
    fun creditsOpenInTheApp() {
        assertTrue(InAppBrowser.opens(ForecastService.ATTRIBUTION_URL))
        assertTrue(InAppBrowser.opens(SnowDepthReport.ATTRIBUTION_URL))
        assertTrue(InAppBrowser.opens("http://example.com/page"))
    }

    @Test
    fun liveStreamsLeaveTheApp() {
        val streams = ResortRepository.bundled().resorts.mapNotNull { it.liveVideoURL }
        assertTrue(streams.isNotEmpty())
        for (stream in streams) assertFalse(InAppBrowser.opens(stream), stream)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "https://www.youtube.com/@lesgetsTV/live",
            "https://youtube.com/watch?v=abc",
            "https://m.youtube.com/watch?v=abc",
            "https://YOUTU.BE/abc",
        ],
    )
    fun youTubeLeavesTheApp(address: String) {
        assertFalse(InAppBrowser.opens(address))
    }

    @Test
    fun aSiteNamedLikeYouTubeStaysInTheApp() {
        assertTrue(InAppBrowser.opens("https://notyoutube.com/live"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "mailto:support@example.com?subject=Flake%20Sight",
            "maps://?daddr=45.7,6.5",
            "app-settings:",
            "tel:+33100000000",
        ],
    )
    fun otherSchemesLeaveTheApp(address: String) {
        assertFalse(InAppBrowser.opens(address))
    }

    @Test
    fun blueskyLeavesTheApp() {
        assertFalse(InAppBrowser.opens("https://bsky.app/profile/example.com"))
    }
}
