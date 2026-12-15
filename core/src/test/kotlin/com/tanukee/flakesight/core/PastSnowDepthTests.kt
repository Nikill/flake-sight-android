package com.tanukee.flakesight.core

import com.tanukee.flakesight.core.SnowfallPeriodTests.Companion.now
import com.tanukee.flakesight.core.SnowfallPeriodTests.Companion.paris
import com.tanukee.flakesight.core.SnowfallPeriodTests.Companion.past
import java.time.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Port of `PastSnowDepthTests.swift`: the model's snow on the ground over the
 * last month and the season. The sentences are the app's, so their tests check
 * the [PastSnowfall.DepthSummary] they read; `sentencesReadInFrench` is the app's strings.
 */
class PastSnowDepthTests {
    private val summit = SnowfallPeriodTests.summit

    /** Every day from 1 November to 14 January, the depth [depth] (index) centimetres on the index-th day (1 November is 0). */
    private fun level(level: ForecastLevel = summit, depth: (Int) -> Double?): PastSnowfall.Level {
        val days = generateSequence(LocalDate.of(2026, 11, 1)) { it.plusDays(1) }.takeWhile { it < LocalDate.of(2027, 1, 15) }
            .mapIndexed { index, date -> PastSnowfall.Day(date, 0.0, depth(index)) }.toList()
        return PastSnowfall.Level(level, days)
    }

    private fun summary(levels: List<PastSnowfall.Level>, period: SnowfallPeriod) = past(levels).depthSummary(period, now, paris)

    @Test
    fun eachPeriodDrawsItsDaysUntilYesterday() {
        val summit = level { it.toDouble() }
        val past = past(listOf(summit))
        val month = past.depths(SnowfallPeriod.LAST_MONTH, summit, now, paris)
        assertEquals(30, month.size)
        assertEquals(LocalDate.of(2026, 12, 16), month.first().date)
        assertEquals(LocalDate.of(2027, 1, 14), month.last().date)
        assertEquals(75, past.depths(SnowfallPeriod.SEASON, summit, now, paris).size)
        assertTrue(past.hasDepths(SnowfallPeriod.SEASON, now, paris))
    }

    @Test
    fun daysWithoutADepthAreLeftOut() {
        val summit = level { if (it % 2 == 0) 50.0 else null }
        assertEquals(38, past(listOf(summit)).depths(SnowfallPeriod.SEASON, summit, now, paris).size)
        val none = level { null }
        assertFalse(past(listOf(none)).hasDepths(SnowfallPeriod.SEASON, now, paris))
        assertNull(summary(listOf(none), SnowfallPeriod.SEASON))
    }

    /** "About 115 cm on the ground at the summit yesterday, +30 cm in the last 30 days." and "+75 cm since 1 November." */
    @Test
    fun theSentenceGivesYesterdaysDepthAndTheChange() {
        // 40 cm on 1 November, a centimetre more each day: 114 on 14 January, 85 on 16 December.
        val levels = listOf(level { 40.0 + it }, level(SnowfallPeriodTests.village) { 10.0 })
        assertEquals(PastSnowfall.DepthSummary.Changed(summit, 115, 30), summary(levels, SnowfallPeriod.LAST_MONTH))
        assertEquals(PastSnowfall.DepthSummary.Changed(summit, 115, 75), summary(levels, SnowfallPeriod.SEASON))
        assertNull(summary(levels, SnowfallPeriod.LAST_WEEK))
    }

    /** "About 45 cm on the ground at the summit yesterday, -30 cm in the last 30 days." */
    @Test
    fun aMeltingPackSaysMinus() {
        assertEquals(PastSnowfall.DepthSummary.Changed(summit, 45, -30), summary(listOf(level { 120.0 - it }), SnowfallPeriod.LAST_MONTH))
    }

    /** "About 50 cm on the ground at the summit yesterday." and "Little or no snow at the summit yesterday." */
    @Test
    fun aSteadyOrMissingPackSaysLess() {
        assertEquals(PastSnowfall.DepthSummary.Steady(summit, 50), summary(listOf(level { 52.0 }), SnowfallPeriod.LAST_MONTH))
        assertEquals(PastSnowfall.DepthSummary.LittleOrNone(summit), summary(listOf(level { 2.0 }), SnowfallPeriod.SEASON))
    }

    @Test
    fun hourlyDepthsAverageIntoDays() {
        val data = """
            {"daily": {"time": ["2027-01-13", "2027-01-14"], "snowfall_sum": [1, 2]},
             "hourly": {"time": ["2027-01-13T00:00", "2027-01-13T12:00", "2027-01-14T00:00"], "snow_depth": [0.8, 0.9, null]}}
        """.trimIndent().encodeToByteArray()
        val days = ForecastService.pastSnowfall(data, ForecastServiceTests.resort(village = null), now).levels.first().days
        assertTrue(abs((days[0].snowDepth ?: 0.0) - 85) < 0.001)
        assertNull(days[1].snowDepth)
        assertEquals(listOf(1.0, 2.0), days.map { it.snowfall })
    }

    @Test
    fun anAnswerWithoutHoursKeepsTheSnowfall() {
        val data = """{"daily": {"time": ["2027-01-13", "2027-01-14"], "snowfall_sum": [1, 2]}}""".encodeToByteArray()
        val days = ForecastService.pastSnowfall(data, ForecastServiceTests.resort(village = null), now).levels.first().days
        assertEquals(listOf(1.0, 2.0), days.map { it.snowfall })
        assertTrue(days.all { it.snowDepth == null })
    }
}
