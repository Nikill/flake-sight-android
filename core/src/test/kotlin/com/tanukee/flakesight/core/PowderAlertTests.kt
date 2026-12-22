package com.tanukee.flakesight.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Port of `PowderAlertTests.swift`: when the forecast earns a powder alert, in
 * which words, and how the log keeps it to one alert per snowy spell. The app
 * writes the sentence, so the wording tests check the values it reads. Dates
 * are fixed to Friday 15 January 2027 in Paris, as in `ForecastDisplayTests`.
 * Keep the two files in step.
 */
class PowderAlertTests {
    private val paris = ZoneId.of("Europe/Paris")
    private val now = ForecastDisplayTests.NOW
    private val friday = LocalDate.of(2027, 1, 15)

    private val resort = Resort(
        id = "alpe-d-huez", name = "Alpe d'Huez", country = "FR", region = "Isère", latitude = 45.09, longitude = 6.07,
        timeZoneIdentifier = "Europe/Paris", websiteURL = "https://example.com", villageAltitude = 1860, summitAltitude = 3330,
        webcams = emptyList(),
    )

    private fun alert(
        summit: List<Double>,
        village: List<Double>? = null,
        threshold: Int = 20,
        window: PowderAlertSettings.Window = PowderAlertSettings.Window.ONE_DAY,
    ): PowderAlert? {
        val forecast = ForecastDisplayTests.forecast(summit, village)
        return PowderAlert.detect(forecast, resort, PowderAlertSettings(isEnabled = true, threshold = threshold, window = window))
    }

    // Detection

    @Test
    fun aDayUnderTheThresholdIsNoAlert() {
        assertNull(alert(listOf(0.0, 19.4, 0.0, 0.0, 0.0)))
    }

    @Test
    fun aDayReachingTheThresholdOnceRoundedIsAnAlert() {
        val alert = alert(listOf(0.0, 19.6, 0.0, 0.0, 0.0))
        assertEquals(ForecastLevel.Summit(2700), alert?.level)
        assertEquals(friday.plusDays(1), alert?.episode?.firstDay)
    }

    @Test
    fun twoDaysAddUpOnlyWithTheLongerWindow() {
        val summit = listOf(0.0, 12.0, 12.0, 0.0, 0.0)
        assertNull(alert(summit, window = PowderAlertSettings.Window.ONE_DAY))
        assertEquals(24.0, alert(summit, window = PowderAlertSettings.Window.TWO_DAYS)?.amount)
    }

    @Test
    fun theAlertCountsTheWholeSpell() {
        // The 24 h threshold is met on Saturday; Friday and Sunday's snow belongs to the same spell.
        val alert = alert(listOf(3.0, 22.0, 5.0, 0.0, 8.0))
        assertEquals(30.0, alert?.amount)
        assertEquals(PowderEpisode(friday, friday.plusDays(2)), alert?.episode)
    }

    @Test
    fun theVillageSpeaksWhenItGetsMore() {
        assertEquals(ForecastLevel.Village(1200), alert(listOf(0.0, 5.0, 0.0), listOf(0.0, 25.0, 0.0))?.level)
    }

    @Test
    fun theSummitWinsATie() {
        assertEquals(ForecastLevel.Summit(2700), alert(listOf(0.0, 25.0, 0.0), listOf(0.0, 25.0, 0.0))?.level)
    }

    @Test
    fun aShortForecastStillCounts() {
        assertEquals(30.0, alert(listOf(30.0), window = PowderAlertSettings.Window.TWO_DAYS)?.amount)
        assertNull(alert(emptyList()))
    }

    // Wording

    @Test
    fun theBodyNamesTheSpellsLastDay() {
        val byMonday = assertNotNull(alert(listOf(0.0, 0.0, 10.0, 22.0, 0.0)))
        assertEquals(32, byMonday.centimetres)
        assertTrue(byMonday.isSummit)
        assertEquals(3, byMonday.daysAhead(now, paris))
        assertEquals(DayOfWeek.MONDAY, byMonday.episode.lastDay.dayOfWeek)
        val byTomorrow = assertNotNull(alert(listOf(0.0, 20.0, 0.0), listOf(0.0, 0.0, 0.0)))
        assertEquals(1, byTomorrow.daysAhead(now, paris))
        val today = assertNotNull(alert(listOf(20.0, 0.0, 0.0)))
        assertEquals(0, today.daysAhead(now, paris))
    }

    @Test
    fun aVillageAlertDoesNotNameTheSummit() {
        val alert = assertNotNull(alert(listOf(0.0, 0.0, 0.0, 5.0), listOf(0.0, 0.0, 0.0, 22.0)))
        assertFalse(alert.isSummit)
        assertEquals(22, alert.centimetres)
        assertEquals(DayOfWeek.MONDAY, alert.episode.lastDay.dayOfWeek)
    }

    @Test
    fun theTitleIsTheResortsName() {
        assertEquals("Alpe d'Huez", alert(listOf(0.0, 30.0))?.title)
    }

    // One alert per spell

    private fun episode(first: Long, last: Long) = PowderEpisode(friday.plusDays(first), friday.plusDays(last))

    @Test
    fun spellsSharingOrTouchingADayAreOne() {
        assertTrue(episode(1, 2).isSameSpell(episode(2, 3)))
        assertTrue(episode(1, 2).isSameSpell(episode(3, 4)))
        assertTrue(episode(3, 4).isSameSpell(episode(1, 2)))
        assertFalse(episode(1, 2).isSameSpell(episode(4, 4)))
        assertFalse(episode(4, 4).isSameSpell(episode(1, 2)))
    }

    @Test
    fun aSpellIsAnnouncedOnceEvenWhenTheForecastStretchesIt() {
        var log = PowderAlertLog()
        val first = assertNotNull(alert(listOf(0.0, 25.0, 0.0, 0.0, 0.0)))
        assertTrue(log.isNew(first))
        log = log.recording(first)
        assertFalse(log.isNew(first))

        // Next check: the spell now lasts until Sunday. Same spell, no new alert.
        val stretched = assertNotNull(alert(listOf(0.0, 25.0, 10.0, 0.0, 0.0)))
        assertFalse(log.isNew(stretched))
        log = log.recording(stretched)
        assertEquals(episode(1, 2), log.episodes[resort.id])

        // A new fall after a dry day is a new spell.
        assertTrue(log.isNew(assertNotNull(alert(listOf(0.0, 0.0, 0.0, 0.0, 25.0)))))
    }

    @Test
    fun endedSpellsAreForgotten() {
        var log = PowderAlertLog().recording(assertNotNull(alert(listOf(25.0, 0.0, 0.0))))
        log = log.pruned(now.plusSeconds(86_400))
        assertEquals(1, log.episodes.size)
        log = log.pruned(now.plusSeconds(3 * 86_400))
        assertTrue(log.episodes.isEmpty())
    }

    @Test
    fun theLogSurvivesASaveAndALoad() {
        val log = PowderAlertLog().recording(assertNotNull(alert(listOf(0.0, 25.0))))
        assertEquals(log, PowderAlertLog.decoded(log.encoded()))
        assertEquals(PowderAlertLog(), PowderAlertLog.decoded(null))
        assertEquals(PowderAlertLog(), PowderAlertLog.decoded("not json"))
    }

    @Test
    fun aSpellIsActiveUntilItsLastDayIsOver() {
        val log = PowderAlertLog().recording(assertNotNull(alert(listOf(0.0, 25.0, 0.0, 0.0, 0.0))))
        val settings = PowderAlertSettings(isEnabled = true)
        val favorites = listOf(resort.id)
        // Announced on Friday for Saturday: active until Saturday ends.
        assertEquals(setOf(resort.id), log.activeResortIDs(now, settings, favorites))
        val saturdayEvening = ForecastDisplayTests.FRIDAY_START.plusSeconds(2 * 86_400 - 60)
        assertEquals(setOf(resort.id), log.activeResortIDs(saturdayEvening, settings, favorites))
        val sunday = ForecastDisplayTests.FRIDAY_START.plusSeconds(2 * 86_400)
        assertTrue(log.activeResortIDs(sunday, settings, favorites).isEmpty())
    }

    @Test
    fun noBadgeWhenAlertsAreOffMutedOrNotAFavourite() {
        val log = PowderAlertLog().recording(assertNotNull(alert(listOf(0.0, 25.0, 0.0, 0.0, 0.0))))
        val favorites = listOf(resort.id)
        assertTrue(log.activeResortIDs(now, PowderAlertSettings(isEnabled = false), favorites).isEmpty())
        val muted = PowderAlertSettings(isEnabled = true, mutedResortIDs = setOf(resort.id))
        assertTrue(log.activeResortIDs(now, muted, favorites).isEmpty())
        assertTrue(log.activeResortIDs(now, PowderAlertSettings(isEnabled = true), emptyList()).isEmpty())
    }

    @Test
    fun anUnreadableLogIsEmpty() {
        assertEquals(PowderAlertLog(), PowderAlertLog.decoded(null))
        assertEquals(PowderAlertLog(), PowderAlertLog.decoded("not json"))
    }

    // Settings

    @Test
    fun settingsDefaultToOffAt20CentimetresIn24Hours() {
        assertEquals(PowderAlertSettings(), PowderAlertSettings.fromStored(false, 0, 0, null))
        val settings = PowderAlertSettings.fromStored(true, 30, 2, setOf("tignes"))
        assertEquals(PowderAlertSettings(true, 30, PowderAlertSettings.Window.TWO_DAYS, setOf("tignes")), settings)
        assertEquals(listOf("val-thorens", "alpe-d-huez"), settings.watchedResortIDs(listOf("val-thorens", "tignes", "alpe-d-huez")))
    }
}
