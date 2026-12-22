package com.tanukee.flakesight.core

import kotlinx.coroutines.runBlocking
import java.time.Duration
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The snow depth over 30 days or the season from the bulletins' history. Port of
 * `SnowDepthTrendTests.swift`: the wording tests check the values the app's
 * sentences read; the loader tests are the app's screen.
 */
class SnowDepthTrendTests {
    companion object {
        /** Friday 15 January 2027, 09:00 in Paris: the month starts on 16 December, the season on 1 November. */
        val now = SnowfallPeriodTests.now

        /** Summit 2,069 m, village 1,650 m, in Mont-Blanc (3). */
        val resort = SnowDepthTests.resort()

        /** A day of a bulletin, [depth] cm at 2,000 m and 2,500 m and 40 cm at 1,500 m on both slopes. */
        fun day(date: String, depth: Int) = SnowDepthReport.Snapshot(
            observedOn = date, snowLineNorth = 1300, snowLineSouth = 1300,
            levels = listOf(
                SnowDepthReport.Level(1500, 40, 40),
                SnowDepthReport.Level(2000, depth, depth),
                SnowDepthReport.Level(2500, depth, depth),
            ),
        )

        val history = SnowDepthHistory(
            massif = 3,
            days = listOf(
                day("2026-11-20", 60),
                day("2026-12-10", 150),
                day("2026-12-20", 120),
                day("2027-01-14", 100),
                day("2027-01-15", 105),
            ),
        )
    }

    // Reading the history

    @Test
    fun theBulletinsAreReadAtTheResortsAltitudes() {
        val trend = assertNotNull(SnowDepthTrend.make(SnowfallPeriod.LAST_MONTH, resort, history, now))
        assertEquals(LocalDate.of(2027, 1, 15), trend.lastDay)
        assertEquals(listOf(ForecastLevel.Summit(2069), ForecastLevel.Village(1650)), trend.levels.map { it.level })
        // The month starts on 16 December: the 10th is left out.
        val summit = trend.levels[0]
        assertEquals(listOf(LocalDate.of(2026, 12, 20), LocalDate.of(2027, 1, 14), LocalDate.of(2027, 1, 15)), summit.points.map { it.date })
        assertEquals(listOf(120, 100, 105), summit.points.map { it.centimetres })
        // Between 40 cm at 1,500 m and 120 cm at 2,000 m, rounded to 5 cm.
        assertEquals(65, trend.levels[1].points.first().centimetres)
    }

    @Test
    fun theSeasonGoesBackTo1November() {
        val trend = assertNotNull(SnowDepthTrend.make(SnowfallPeriod.SEASON, resort, history, now))
        assertEquals(5, trend.levels[0].points.size)
        assertEquals(SnowDepthTrend.Point(LocalDate.of(2026, 12, 10), 150), trend.levels[0].maximum)
        assertEquals(SnowDepthTrend.Point(LocalDate.of(2027, 1, 15), 105), trend.levels[0].latest)
    }

    @Test
    fun nothingWithoutEnoughBulletins() {
        val oneDay = SnowDepthHistory(massif = 3, days = listOf(day("2027-01-15", 105)))
        val otherMassif = SnowDepthHistory(massif = 5, days = history.days)
        for (candidate in listOf(null, oneDay, otherMassif)) {
            assertNull(SnowDepthTrend.make(SnowfallPeriod.LAST_MONTH, resort, candidate, now))
        }
        // A resort outside the bulletins' massifs.
        assertNull(SnowDepthTrend.make(SnowfallPeriod.LAST_MONTH, SnowDepthTests.resort(massif = null), history, now))
        // The bulletin's own week is drawn elsewhere.
        assertNull(SnowDepthTrend.make(SnowfallPeriod.LAST_WEEK, resort, history, now))
    }

    @Test
    fun noSeasonFromMayToOctober() {
        val june = SnowfallPeriodTests.instant(2027, 6, 15)
        assertNull(SnowDepthTrend.make(SnowfallPeriod.SEASON, resort, history, june))
        // The month reaches no day of a history that ended in the spring.
        assertNull(SnowDepthTrend.make(SnowfallPeriod.LAST_MONTH, resort, history, june))
    }

    // Wording: the values the app's sentences read

    @Test
    fun eachLevelSaysItsLastAndHighestDays() {
        val summit = assertNotNull(SnowDepthTrend.make(SnowfallPeriod.SEASON, resort, history, now)).levels[0]
        assertEquals(false, summit.endsAtItsHighest)
        assertEquals(105, summit.latest?.centimetres)
        assertEquals(LocalDate.of(2026, 12, 10), summit.maximum?.date)
    }

    @Test
    fun aLastDayThatIsTheDeepestSaysSo() {
        val level = SnowDepthTrend.Level(
            ForecastLevel.Summit(2069),
            listOf(SnowDepthTrend.Point(LocalDate.of(2027, 1, 13), 80), SnowDepthTrend.Point(LocalDate.of(2027, 1, 14), 90)),
        )
        assertTrue(level.endsAtItsHighest)
    }

    // The website's file

    @Test
    fun decodesTheWebsitesFile() {
        val json = """
            {"version":1,"massif":3,"days":[
            {"observedOn":"2026-12-04","snowLineNorth":1300,"snowLineSouth":null,"levels":[{"altitude":1500,"north":60,"south":40}]},
            {"observedOn":"2026-12-05","snowLineNorth":1300,"snowLineSouth":1400,"levels":[{"altitude":1500,"north":60,"south":null}]}
            ]}
        """.trimIndent()
        val decoded = SnowDepthReport.json.decodeFromString<SnowDepthHistory>(json)
        assertEquals(3, decoded.massif)
        assertEquals(listOf("2026-12-04", "2026-12-05"), decoded.days.map { it.observedOn })
        assertNull(decoded.days[0].snowLineSouth)
        assertEquals("https://tanukee.com/flake-sight/snow-depth-history/3.json", SnowDepthHistory.url(3))
    }

    @Test
    fun theHistoryIsFetchedOnceADay() = runBlocking<Unit> {
        val clock = TestClock(now)
        val url = "stub://history-cache.test/3.json"
        val http = StubHttpClient(mapOf(url to HttpResponse(200, emptyMap(), SnowDepthReport.json.encodeToString(history).encodeToByteArray())))
        val service = SnowDepthHistoryService(http, { "stub://history-cache.test/$it.json" }) { clock.now }

        assertNull(service.cachedHistory(3))
        assertEquals(history, service.history(3))
        clock.advance(Duration.ofHours(12))
        service.history(3)
        assertEquals(1, http.requestCount(url))
        // After midnight in France, today's bulletin may be in.
        clock.advance(Duration.ofHours(3))
        assertNull(service.cachedHistory(3))
    }

    @Test
    fun anotherMassifsFileIsRejected() {
        val url = "stub://history-wrong.test/5.json"
        val http = StubHttpClient(mapOf(url to HttpResponse(200, emptyMap(), SnowDepthReport.json.encodeToString(history).encodeToByteArray())))
        val service = SnowDepthHistoryService(http, { "stub://history-wrong.test/$it.json" })
        assertFailsWith<Exception> { runBlocking { service.history(5) } }
    }
}
