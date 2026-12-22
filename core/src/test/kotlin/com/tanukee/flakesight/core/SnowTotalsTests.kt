package com.tanukee.flakesight.core

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.time.Duration
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of `SnowTotalsTests.swift`: the bulk snowfall request behind the list's snow sorts. Keep the two files in step. */
class SnowTotalsTests {
    companion object {
        const val BASE = "stub://snow.test/v1/forecast"

        fun resort(id: String, summit: Int? = 2700, village: Int? = 1650) =
            ForecastServiceTests.resort(id = id, village = village, summit = summit)

        /** Seven past days then five forecast days, and the `current` block when given (its JSON object, without braces). */
        fun location(snow: String = "1, 0, 0, 0, 0, 2, null, 0.5, 10, 0, 4, 0", current: String? = null): String {
            val days = (8..19).joinToString(", ") { "\"2027-01-%02d\"".format(it) }
            val currentBlock = current?.let { ", \"current\": {$it}" }.orEmpty()
            return """{"latitude": 45.76, "longitude": 6.59, "daily": {"time": [$days], "snowfall_sum": [$snow]}$currentBlock}"""
        }

        /** The entry without its days, which the totals tests leave aside. */
        fun withoutDays(entry: SnowTotals.Entry?): SnowTotals.Entry? = entry?.copy(days = emptyList())

        val resorts = listOf(resort("a"), resort("b"))
        val body = "[${location()}, ${location(snow = "0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 30")}]"
    }

    private val clock = TestClock(ForecastServiceTests.now)
    private val url = ForecastService.snowTotalsRequestURL(resorts, BASE)
    private val http = StubHttpClient(mapOf(url to HttpResponse(200, emptyMap(), body.encodeToByteArray())))
    private val service = ForecastService(http, BASE) { clock.now }

    // Request

    @Test
    fun oneLocationPerResortAtItsSummit() {
        assertEquals(
            "$BASE?latitude=45.76,45.76&longitude=6.59,6.59&elevation=2700,1650&daily=weather_code,snowfall_sum&current=weather_code,is_day&past_days=7&forecast_days=5&timezone=Europe/Paris,Europe/Paris",
            ForecastService.snowTotalsRequestURL(listOf(resort("a"), resort("b", summit = null)), BASE),
        )
    }

    @Test
    fun resortsWithoutAltitudeGoInARequestOfTheirOwn() {
        val batches = ForecastService.snowTotalsBatches(listOf(resort("a"), resort("c", summit = null, village = null), resort("b")))
        assertEquals(listOf(listOf("a", "b"), listOf("c")), batches.map { batch -> batch.map { it.id } })
        assertFalse("elevation" in ForecastService.snowTotalsRequestURL(batches[1], BASE))
    }

    @Test
    fun theCatalogueIsSplitIntoBatches() {
        val resorts = ResortRepository.bundled().resorts
        val batches = ForecastService.snowTotalsBatches(resorts)
        assertTrue(batches.all { it.size <= ForecastService.SNOW_TOTALS_BATCH_SIZE })
        assertEquals(resorts.size, batches.flatten().size)
    }

    // Parsing

    @Test
    fun pastDaysAreRecentAndTheRestIsForecast() {
        val entries = ForecastService.snowTotalsEntries(body.encodeToByteArray(), resorts)
        assertEquals(SnowTotals.Entry(recent = 3.0, forecast = 14.5), withoutDays(entries["a"]))
        assertEquals(SnowTotals.Entry(recent = 0.0, forecast = 30.0), withoutDays(entries["b"]))
    }

    /** The days come along for the top resort banner, each with its sky when the answer has a daily weather code. */
    @Test
    fun everyDayComesWithItsSnowAndSky() {
        val days = (8..19).joinToString(", ") { "\"2027-01-%02d\"".format(it) }
        val body = """{"daily": {"time": [$days], "weather_code": [0, 1, 2, 3, 45, 61, 71, 0, 0, 0, 0, null], """ +
            """"snowfall_sum": [1, 0, 0, 0, 0, 2, null, 0.5, 10, 0, 4, 0]}}"""
        val entry = ForecastService.snowTotalsEntries(body.encodeToByteArray(), listOf(resort("a")))["a"]!!
        assertEquals(12, entry.days.size)
        assertEquals(listOf(1.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0, 0.5, 10.0, 0.0, 4.0, 0.0), entry.days.map { it.snowfall })
        assertEquals(
            listOf(
                WeatherCondition.CLEAR, WeatherCondition.PARTLY_CLOUDY, WeatherCondition.PARTLY_CLOUDY, WeatherCondition.CLOUDY,
                WeatherCondition.FOG, WeatherCondition.RAIN, WeatherCondition.SNOW, WeatherCondition.CLEAR, WeatherCondition.CLEAR,
                WeatherCondition.CLEAR, WeatherCondition.CLEAR, null,
            ),
            entry.days.map { it.condition },
        )
        assertEquals(LocalDate.of(2027, 1, 8), entry.days.first().date)
    }

    /** Without a daily weather code the days have no sky, and the totals stand. */
    @Test
    fun daysWithoutWeatherCodeHaveNoSky() {
        val entries = ForecastService.snowTotalsEntries(body.encodeToByteArray(), resorts)
        assertEquals(12, entries["a"]?.days?.size)
        assertTrue(entries["a"]!!.days.all { it.condition == null })
    }

    @Test
    fun theCurrentWeatherComesWithTheTotals() {
        val body = "[${location(current = "\"time\": \"2027-01-15T14:00\", \"interval\": 900, \"weather_code\": 2, \"is_day\": 1")}, " +
            "${location(current = "\"weather_code\": 0, \"is_day\": 0")}]"
        val entries = ForecastService.snowTotalsEntries(body.encodeToByteArray(), resorts)
        assertEquals(SnowTotals.Entry(3.0, 14.5, CurrentWeather(WeatherCondition.PARTLY_CLOUDY, isDay = true)), withoutDays(entries["a"]))
        assertEquals(CurrentWeather(WeatherCondition.CLEAR, isDay = false), entries["b"]?.current)
    }

    /** The sky is a bonus on the totals: without it they still count. */
    @Test
    fun aMissingCurrentWeatherLeavesTheTotals() {
        val body = "[${location(current = "\"weather_code\": null, \"is_day\": 1")}, ${location(current = "")}]"
        val entries = ForecastService.snowTotalsEntries(body.encodeToByteArray(), resorts)
        assertEquals(SnowTotals.Entry(3.0, 14.5), withoutDays(entries["a"]))
        assertEquals(SnowTotals.Entry(3.0, 14.5), withoutDays(entries["b"]))
        assertTrue(entries.values.all { it.current == null })
    }

    @Test
    fun currentWeatherIsNilForAResortNotFetched() {
        val totals = SnowTotals(mapOf("a" to SnowTotals.Entry(0.0, 0.0, CurrentWeather(WeatherCondition.FOG, isDay = true))), ForecastServiceTests.now)
        assertEquals(CurrentWeather(WeatherCondition.FOG, isDay = true), totals.currentWeather("a"))
        assertNull(totals.currentWeather("missing"))
    }

    @Test
    fun aSingleLocationIsAccepted() {
        assertEquals(setOf("a"), ForecastService.snowTotalsEntries(location().encodeToByteArray(), listOf(resort("a"))).keys)
    }

    @Test
    fun theWrongNumberOfLocationsIsRejected() {
        assertFailsWith<ForecastError.MalformedResponse> { ForecastService.snowTotalsEntries(location().encodeToByteArray(), resorts) }
    }

    @Test
    fun theWrongNumberOfDaysIsRejected() {
        val ragged = "[${location(snow = "0, 1")}, ${location()}]"
        assertFailsWith<ForecastError.MalformedResponse> { ForecastService.snowTotalsEntries(ragged.encodeToByteArray(), resorts) }
    }

    /** The app formats the centimetres; under one, or for a resort not fetched, there is nothing to show. */
    @Test
    fun labelsSkipLessThanACentimetre() {
        val totals = SnowTotals(mapOf("a" to SnowTotals.Entry(recent = 0.4, forecast = 12.3)), ForecastServiceTests.now)
        assertEquals(12, totals.centimetres(SnowTotals.Kind.FORECAST, "a"))
        assertNull(totals.centimetres(SnowTotals.Kind.RECENT, "a"))
        assertNull(totals.centimetres(SnowTotals.Kind.FORECAST, "missing"))
    }

    // Cache

    @Test
    fun recentTotalsAreReused() = runBlocking<Unit> {
        val first = service.snowTotals(resorts)
        clock.advance(Duration.ofMinutes(29))
        assertEquals(first, service.snowTotals(resorts))
        assertEquals(first, service.cachedSnowTotals(resorts))
        assertEquals(1, http.requestCount(url))

        clock.advance(Duration.ofMinutes(2))
        assertNull(service.cachedSnowTotals(resorts))
        service.snowTotals(resorts)
        assertEquals(2, http.requestCount(url))
    }

    @Test
    fun totalsMissingAResortAreNotReused() = runBlocking<Unit> {
        service.snowTotals(resorts)
        assertNull(service.cachedSnowTotals(resorts + resort("c")))
    }

    @Test
    fun concurrentCallersShareOneLoad() = runBlocking<Unit> {
        val first = async { service.snowTotals(resorts) }
        val second = async { service.snowTotals(resorts) }
        assertEquals(first.await(), second.await())
        assertEquals(1, http.requestCount(url))
    }
}
