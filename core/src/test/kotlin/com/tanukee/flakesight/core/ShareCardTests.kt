package com.tanukee.flakesight.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Port of `ShareCardTests.swift`. The app writes the sentences, so the
 * wording tests become tests of the values it formats; `linesReadInFrench`
 * has no counterpart (the French strings live in `values-fr`). Dates are fixed
 * to Friday 15 January 2027 in Paris, as in `ForecastDisplayTests`. Keep the
 * two files in step.
 */
class ShareCardTests {
    private val now = ForecastDisplayTests.NOW
    private val paris = ZoneId.of("Europe/Paris")

    private val resort = Resort(
        id = "les-saisies", name = "Les Saisies", country = "FR", region = "Savoie", latitude = 45.76, longitude = 6.53,
        timeZoneIdentifier = "Europe/Paris", websiteURL = "https://example.com", villageAltitude = 1650, summitAltitude = 2069,
        avalancheMassif = 3, webcams = emptyList(),
    )

    private val webcam = Webcam(
        id = "les-saisies.bisanne-1500", resortID = "les-saisies", name = "Bisanne 1500", provider = WebcamProviderType.WEBCAM_HD,
        sourcePageURL = "https://example.com/cam", attribution = WebcamAttribution(providerName = "Webcam HD", owner = "Les Saisies"), capabilities = emptySet(),
    )

    private val depth = SnowDepthReading(
        levels = listOf(
            SnowDepthReading.Level(ForecastLevel.Summit(2069), SnowDepthReading.Depth(105, false)),
            SnowDepthReading.Level(ForecastLevel.Village(1650), SnowDepthReading.Depth(60, false)),
        ),
        // Thursday 14 January 2027.
        observedOn = LocalDate.of(2027, 1, 14),
        massifName = "Beaufortain",
    )

    /** The resort's forecast, from `ForecastDisplayTests`' daily figures. */
    private fun forecast(summit: List<Double>, village: List<Double>): ResortForecast {
        val test = ForecastDisplayTests.forecast(summit, village)
        return ResortForecast(resort.id, test.levels, test.fetchedAt)
    }

    /** 17 cm at the summit over Saturday and Sunday, a little in the village. */
    private val snowyForecast = forecast(listOf(0.0, 7.0, 10.0, 0.0, 0.0), listOf(0.0, 2.0, 3.0, 0.0, 0.0))

    private fun card(
        capturedAt: Instant? = now.minusSeconds(20 * 60),
        attribution: WebcamAttribution = webcam.attribution,
        snowDepth: SnowDepthReading? = depth,
        forecast: ResortForecast? = snowyForecast,
        isPastImage: Boolean = false,
    ) = ShareCard.of(resort, webcam, capturedAt, attribution, snowDepth, forecast, isPastImage, now)

    @Test
    fun everyLineOfALatestImage() {
        val card = card()
        assertEquals("Les Saisies", card.resortName)
        assertEquals("Bisanne 1500", card.webcamName)
        assertEquals(now.minusSeconds(20 * 60).atZone(paris), card.capturedAt)
        assertFalse(card.captureShowsYear)
        assertEquals(depth, card.snowDepth)
        assertEquals(SnowSummary(ForecastLevel.Summit(2700), 17, LocalDate.of(2027, 1, 17)), card.snowSummary)
        assertEquals(LocalDate.of(2027, 1, 15), card.forecastFetchedOn)
        assertEquals("Les Saisies", card.owner)
        assertEquals("Webcam HD", card.providerName)
    }

    /** The capture time is in the resort's time zone, whatever the device's. */
    @Test
    fun captureTimeIsTheResortsClock() {
        // 07:40 UTC is 08:40 in Paris in January.
        val captured = card(capturedAt = Instant.ofEpochSecond(1_800_000_000 - 20 * 60)).capturedAt!!
        assertEquals(8, captured.hour)
        assertEquals(40, captured.minute)
        assertEquals(15, captured.dayOfMonth)
    }

    @Test
    fun aPictureFromAnotherYearGivesTheYear() {
        val card = card(capturedAt = now.minusSeconds(300L * 86_400))
        assertTrue(card.captureShowsYear)
        assertEquals(2026, card.capturedAt?.year)
    }

    @Test
    fun unknownCaptureTimeIsSaidSo() {
        assertNull(card(capturedAt = null).capturedAt)
        assertFalse(card(capturedAt = null).captureShowsYear)
    }

    /** "Today" would be wrong once the post is read tomorrow: the card keeps the date. */
    @Test
    fun snowTodayIsDated() {
        val today = forecast(listOf(5.0, 0.0, 0.0, 0.0, 0.0), listOf(0.0, 0.0, 0.0, 0.0, 0.0))
        assertEquals(SnowSummary(ForecastLevel.Summit(2700), 5, LocalDate.of(2027, 1, 15)), card(forecast = today).snowSummary)
    }

    @Test
    fun creditWithoutAnOwnerNamesTheProvider() {
        val card = card(attribution = WebcamAttribution(providerName = "Skaping"))
        assertNull(card.owner)
        assertEquals("Skaping", card.providerName)
    }

    @Test
    fun noBulletinNoDepth() {
        assertNull(card(snowDepth = null).snowDepth)
        assertNull(card(snowDepth = depth.copy(levels = emptyList())).snowDepth)
    }

    @Test
    fun noSnowExpectedNoForecastLine() {
        val dry = forecast(listOf(0.0, 0.0, 0.0, 0.0, 0.0), listOf(0.0, 0.0, 0.0, 0.0, 0.0))
        assertNull(card(forecast = dry).snowSummary)
        assertNull(card(forecast = dry).forecastFetchedOn)
        assertNull(card(forecast = null).snowSummary)
    }

    @Test
    fun anotherResortsForecastIsIgnored() {
        val other = ResortForecast("tignes", snowyForecast.levels, now)
        assertNull(card(forecast = other).snowSummary)
    }

    /** Today's snow under a picture from days ago would describe something the picture does not show. */
    @Test
    fun aPastImageKeepsOnlyItsOwnFacts() {
        val card = card(isPastImage = true)
        assertEquals(now.minusSeconds(20 * 60).atZone(paris), card.capturedAt)
        assertEquals("Les Saisies", card.owner)
        assertNull(card.snowDepth)
        assertNull(card.snowSummary)
        assertNull(card.forecastFetchedOn)
    }

    @Test
    fun fileNameHasNoSlash() {
        assertEquals("Flake Sight - Les Saisies - Bisanne 1500.jpg", card().fileName)
        val slashed = webcam.copy(id = "x.y", name = "Front de neige 1/2", attribution = WebcamAttribution(providerName = "R"))
        val card = ShareCard.of(resort, slashed, null, slashed.attribution, null, null, false, now)
        assertEquals("Flake Sight - Les Saisies - Front de neige 1 2.jpg", card.fileName)
    }
}
