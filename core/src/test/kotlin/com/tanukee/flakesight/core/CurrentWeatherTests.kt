package com.tanukee.flakesight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Port of `CurrentWeatherTests.swift`: the sky the map's Weather Now layer draws.
 * The pictograms and "Partly cloudy now" are the app's, so only the decoding is tested here.
 */
class CurrentWeatherTests {
    @Test
    fun openMeteoCodesAreFoldedLikeTheForecast() {
        assertEquals(CurrentWeather(WeatherCondition.SNOW, isDay = true), CurrentWeather.of(73, 1))
        assertEquals(CurrentWeather(WeatherCondition.PARTLY_CLOUDY, isDay = false), CurrentWeather.of(1, 0))
        // Without `is_day`, day is assumed.
        assertEquals(CurrentWeather(WeatherCondition.CLEAR, isDay = true), CurrentWeather.of(0, null))
        assertNull(CurrentWeather.of(null, 1))
    }
}
