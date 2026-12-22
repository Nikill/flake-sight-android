package com.tanukee.flakesight.core

import java.time.Duration
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The resort the banner over the list puts forward. Port of `TopResortTests.swift`. */
class TopResortTests {
    companion object {
        /** 15 January 2027, 09:00 in Paris. */
        val morning = ForecastServiceTests.now

        /** The same day, 16:00 in Paris. */
        val afternoon = morning.plus(Duration.ofHours(7))
        val user = Coordinate(45.90, 6.12)

        fun resort(id: String, latitude: Double) = Resort(
            id = id, name = id, country = "FR", region = "R", latitude = latitude, longitude = 6.5,
            timeZoneIdentifier = "Europe/Paris", websiteURL = "https://example.com",
            villageAltitude = 1200, summitAltitude = 2400, webcams = emptyList(),
        )

        /** Seven past days from 8 January, then today (15 January) and four forecast days. */
        fun days(snow: List<Double>, skies: List<WeatherCondition?>): List<SnowTotals.Day> {
            val first = LocalDate.of(2027, 1, 8)
            return snow.zip(skies).mapIndexed { index, (snowfall, sky) -> SnowTotals.Day(first.plusDays(index.toLong()), snowfall, sky) }
        }

        private val clear = WeatherCondition.CLEAR
        private val cloudy = WeatherCondition.CLOUDY
        private val snowy = WeatherCondition.SNOW

        /** 15 cm over the four days before today, sunny today and tomorrow. */
        val powderDays = days(
            listOf(0.0, 0.0, 0.0, 5.0, 5.0, 3.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0),
            listOf(snowy, snowy, snowy, snowy, snowy, snowy, snowy, clear, clear, cloudy, cloudy, cloudy),
        )

        fun totals(days: Map<String, List<SnowTotals.Day>>) =
            SnowTotals(days.mapValues { SnowTotals.Entry(0.0, 0.0, days = it.value) }, morning)
    }

    @Test
    fun theNearestQualifyingResortWins() {
        val near = resort("near", 46.0)
        val far = resort("far", 45.0)
        val top = assertNotNull(TopResort.pick(listOf(far, near), totals(mapOf("near" to powderDays, "far" to powderDays)), user, now = morning))
        assertEquals("near", top.resort.id)
        assertEquals(15.0, top.freshSnow)
        assertEquals(TopResort.Day.TODAY, top.day)
        assertEquals(WeatherCondition.CLEAR, top.condition)
    }

    @Test
    fun aNearerResortWithoutSunIsSkipped() {
        val grey = days(listOf(0.0, 0.0, 0.0, 5.0, 5.0, 3.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0), List(12) { cloudy })
        val top = TopResort.pick(
            listOf(resort("near", 46.0), resort("far", 45.0)), totals(mapOf("near" to grey, "far" to powderDays)), user, now = morning,
        )
        assertEquals("far", top?.resort?.id)
    }

    /** "far" is about 100 km from the user: out of a 50 km radius, in a 150 km one. */
    @Test
    fun resortsBeyondTheRadiusAreLeftOut() {
        val far = resort("far", 45.0)
        val totals = totals(mapOf("far" to powderDays))
        assertNull(TopResort.pick(listOf(far), totals, user, radius = 50, now = morning))
        assertEquals("far", TopResort.pick(listOf(far), totals, user, radius = 150, now = morning)?.resort?.id)
    }

    /** The label ("250 km", or miles) is the app's. */
    @Test
    fun theDefaultRadiusIsOneOfTheOptions() {
        assertTrue(TopResort.DEFAULT_RADIUS in TopResort.radiusOptions)
    }

    @Test
    fun tooLittleFreshSnowQualifiesNoResort() {
        val light = days(listOf(20.0, 20.0, 0.0, 2.0, 2.0, 2.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0), List(12) { clear })
        assertNull(TopResort.pick(listOf(resort("a", 46.0)), totals(mapOf("a" to light)), user, now = morning))
    }

    /** Late in the day the banner speaks of tomorrow, and today's snow counts as fresh. */
    @Test
    fun theAfternoonLooksAtTomorrow() {
        val snowingToday = days(
            listOf(0.0, 0.0, 0.0, 0.0, 0.0, 2.0, 4.0, 12.0, 0.0, 0.0, 0.0, 0.0),
            listOf(clear, clear, clear, clear, snowy, snowy, snowy, snowy, WeatherCondition.PARTLY_CLOUDY, cloudy, cloudy, cloudy),
        )
        val resort = resort("a", 46.0)
        assertNull(TopResort.pick(listOf(resort), totals(mapOf("a" to snowingToday)), user, now = morning))
        val top = assertNotNull(TopResort.pick(listOf(resort), totals(mapOf("a" to snowingToday)), user, now = afternoon))
        assertEquals(TopResort.Day.TOMORROW, top.day)
        assertEquals(18.0, top.freshSnow)
        assertEquals(WeatherCondition.PARTLY_CLOUDY, top.condition)
    }

    @Test
    fun noDaysNoBanner() {
        val totals = SnowTotals(mapOf("a" to SnowTotals.Entry(30.0, 0.0)), morning)
        assertNull(TopResort.pick(listOf(resort("a", 46.0)), totals, user, now = morning))
    }

    /** The banner shows whole centimetres; its sentences are the app's. */
    @Test
    fun wording() {
        val top = TopResort(resort("a", 46.0), 24.6, TopResort.Day.TODAY, WeatherCondition.CLEAR, 12_000.0)
        assertEquals(25, top.freshSnowCentimetres)
        assertEquals(4, TopResort.FRESH_SNOW_DAYS)
    }
}
