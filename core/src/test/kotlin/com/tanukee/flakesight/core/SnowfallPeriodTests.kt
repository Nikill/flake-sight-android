package com.tanukee.flakesight.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Port of `SnowfallPeriodTests.swift`: the periods the advanced weather screen
 * adds the past snow over. The sentences are the app's, so their tests check the
 * totals they read; `sentencesReadInFrench` is the app's French strings.
 */
class SnowfallPeriodTests {
    companion object {
        val paris: ZoneId = ZoneId.of("Europe/Paris")
        val summit = ForecastLevel.Summit(2700)
        val village = ForecastLevel.Village(1650)

        fun instant(year: Int, month: Int, day: Int, hour: Int = 0): Instant =
            ZonedDateTime.of(year, month, day, hour, 0, 0, 0, paris).toInstant()

        /** Friday 15 January 2027, 09:00 in Paris. */
        val now: Instant = instant(2027, 1, 15, 9)

        /** Every day from [first] to the day before [end], with [snow] centimetres on the days [snowy] says. */
        fun level(
            level: ForecastLevel,
            snow: Double,
            first: LocalDate = LocalDate.of(2026, 11, 1),
            end: LocalDate = LocalDate.of(2027, 1, 15),
            snowy: (LocalDate) -> Boolean = { true },
        ): PastSnowfall.Level {
            val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it < end }
                .map { PastSnowfall.Day(it, if (snowy(it)) snow else 0.0) }.toList()
            return PastSnowfall.Level(level, days)
        }

        fun past(levels: List<PastSnowfall.Level>) = PastSnowfall("test", levels, now)
    }

    // Periods

    @Test
    fun theSeasonStartsOnTheFirstOfNovember() {
        for (date in listOf(instant(2026, 11, 1, 8), instant(2026, 12, 31, 23), instant(2027, 1, 15, 9), instant(2027, 4, 30, 23))) {
            assertEquals(LocalDate.of(2026, 11, 1), SnowfallPeriod.seasonStart(date, paris))
            assertEquals(SnowfallPeriod.entries, SnowfallPeriod.available(date, paris))
        }
    }

    @Test
    fun thereIsNoSeasonFromMayToOctober() {
        for (date in listOf(instant(2027, 5, 1, 0), instant(2026, 8, 15, 12), instant(2026, 10, 31, 23))) {
            assertNull(SnowfallPeriod.seasonStart(date, paris))
            assertEquals(listOf(SnowfallPeriod.LAST_WEEK, SnowfallPeriod.LAST_MONTH), SnowfallPeriod.available(date, paris))
            assertNull(SnowfallPeriod.SEASON.firstDay(date, paris))
        }
    }

    @Test
    fun theSeasonFollowsTheResortsDay() {
        // 23:30 on 31 October in Paris is already 1 November in Tokyo.
        val date = instant(2026, 10, 31, 23) + Duration.ofMinutes(30)
        assertNull(SnowfallPeriod.seasonStart(date, paris))
        assertNotNull(SnowfallPeriod.seasonStart(date, ZoneId.of("Asia/Tokyo")))
    }

    @Test
    fun periodsCountBackFromToday() {
        assertEquals(LocalDate.of(2027, 1, 8), SnowfallPeriod.LAST_WEEK.firstDay(now, paris))
        assertEquals(LocalDate.of(2026, 12, 16), SnowfallPeriod.LAST_MONTH.firstDay(now, paris))
        assertEquals(LocalDate.of(2026, 11, 1), SnowfallPeriod.SEASON.firstDay(now, paris))
    }

    @Test
    fun oneRequestCoversTheMonthAndTheSeason() {
        assertEquals(LocalDate.of(2026, 11, 1)..LocalDate.of(2027, 1, 14), SnowfallPeriod.pastSnowfallDays(now, paris))
        // Early in the season the month reaches further back.
        assertEquals(LocalDate.of(2026, 10, 11)..LocalDate.of(2026, 11, 9), SnowfallPeriod.pastSnowfallDays(instant(2026, 11, 10, 9), paris))
        // Out of season, the month alone.
        assertEquals(LocalDate.of(2026, 7, 16)..LocalDate.of(2026, 8, 14), SnowfallPeriod.pastSnowfallDays(instant(2026, 8, 15, 9), paris))
    }

    // Totals and sentences

    @Test
    fun totalsAddUpTheDaysOfEachPeriod() {
        val summit = level(summit, 2.0)
        val past = past(listOf(summit))
        // 1 November to 14 January: 75 days.
        assertEquals(150.0, past.total(SnowfallPeriod.SEASON, summit, now, paris))
        assertEquals(60.0, past.total(SnowfallPeriod.LAST_MONTH, summit, now, paris))
        assertEquals(14.0, past.total(SnowfallPeriod.LAST_WEEK, summit, now, paris))
    }

    @Test
    fun aMissingDayLeavesTheTotalUnknown() {
        val summit = level(summit, 2.0, end = LocalDate.of(2027, 1, 14))
        assertNull(past(listOf(summit)).total(SnowfallPeriod.LAST_MONTH, summit, now, paris))
        // An answer from yesterday lacks yesterday.
        val full = level(Companion.summit, 2.0)
        assertNull(past(listOf(full)).total(SnowfallPeriod.LAST_MONTH, full, now + Duration.ofDays(1), paris))
    }

    /** "In the last 30 days: 61 cm at the summit, none in the village." */
    @Test
    fun theMonthNamesEveryLevel() {
        val past = past(listOf(level(summit, 2.04), level(village, 0.01)))
        assertEquals(listOf(summit to 61, village to null), past.totals(SnowfallPeriod.LAST_MONTH, now, paris))
    }

    /** "Since 1 November: 150 cm at the summit, 38 cm in the village." */
    @Test
    fun theSeasonCountsFromTheFirstOfNovember() {
        val past = past(listOf(level(summit, 2.0), level(village, 0.5)))
        assertEquals(listOf(summit to 150, village to 38), past.totals(SnowfallPeriod.SEASON, now, paris))
    }

    /** "No snow in the last 30 days." and "No snow since 1 November." */
    @Test
    fun noSnowIsSaidForTheWholePeriod() {
        val past = past(listOf(level(summit, 0.0), level(village, 0.0)))
        assertEquals(listOf(summit to null, village to null), past.totals(SnowfallPeriod.LAST_MONTH, now, paris))
        assertEquals(listOf(summit to null, village to null), past.totals(SnowfallPeriod.SEASON, now, paris))
    }

    @Test
    fun aLevelWithoutItsTotalSilencesTheSentence() {
        val past = past(listOf(level(summit, 2.0), level(village, 1.0, end = LocalDate.of(2027, 1, 10))))
        assertNull(past.totals(SnowfallPeriod.SEASON, now, paris))
    }

    @Test
    fun theLastWeekIsLeftToTheDailyForecast() {
        assertNull(past(listOf(level(summit, 2.0))).totals(SnowfallPeriod.LAST_WEEK, now, paris))
    }
}
