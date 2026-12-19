package com.tanukee.flakesight.core

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Resorts outside France and their photos (decision D28). Port of `InternationalCatalogTests.swift`. */
class InternationalCatalogTests {
    private fun resort(
        id: String = "zermatt",
        country: String = "CH",
        region: String = "Valais",
        latitude: Double = 46.02,
        longitude: Double = 7.75,
        timeZone: String = "Europe/Zurich",
        avalancheMassif: Int? = null,
        photo: ResortPhoto? = null,
    ) = Resort(
        id = id, name = id.replaceFirstChar { it.uppercase() }, country = country, region = region,
        latitude = latitude, longitude = longitude, timeZoneIdentifier = timeZone,
        websiteURL = "https://example.com", villageAltitude = 1620, summitAltitude = 3883,
        avalancheMassif = avalancheMassif, photo = photo, webcams = emptyList(),
    )

    private fun photo(license: String, licenseURL: String? = "https://creativecommons.org/licenses/by-sa/4.0/") = ResortPhoto(
        imageURL = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Zermatt.jpg/1280px-Zermatt.jpg",
        author = "Jane Doe",
        license = license,
        licenseURL = licenseURL,
        sourceURL = "https://commons.wikimedia.org/wiki/File:Zermatt.jpg",
    )

    @Test
    fun aSwissResortWithoutWebcamFollowsTheRules() {
        assertEquals(emptyList(), CatalogRules.problems(resort()))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = ';',
        value = [
            "cervinia; IT; Vallée d'Aoste; 45.93; 7.63; Europe/Rome",
            "st-anton; AT; Tyrol; 47.13; 10.27; Europe/Vienna",
            "grandvalira; AD; Canillo; 42.57; 1.66; Europe/Andorra",
            "baqueira-beret; ES; Catalogne; 42.70; 0.93; Europe/Madrid",
            "sierra-nevada; ES; Andalousie; 37.09; -3.40; Europe/Madrid",
            "vail; US; Colorado; 39.61; -106.37; America/Denver",
            "alyeska; US; Alaska; 60.97; -149.10; America/Anchorage",
            "niseko-grand-hirafu; JP; Hokkaidō; 42.86; 140.70; Asia/Tokyo",
            "hakuba-happo-one; JP; Nagano; 36.70; 137.81; Asia/Tokyo",
        ],
    )
    fun everyCountryHasItsMountains(id: String, country: String, region: String, latitude: Double, longitude: Double, timeZone: String) {
        val resort = resort(id, country, region, latitude, longitude, timeZone)
        assertEquals(emptyList(), CatalogRules.problems(resort))
    }

    @Test
    fun swappedCoordinatesAWrongRegionOrZoneAreCaught() {
        assertFalse(CatalogRules.problems(resort(latitude = 7.75, longitude = 46.02)).isEmpty())
        assertFalse(CatalogRules.problems(resort(region = "Savoie")).isEmpty())
        assertFalse(CatalogRules.problems(resort(timeZone = "Europe/Paris")).isEmpty())
        assertFalse(
            CatalogRules.problems(resort(country = "DE", region = "Bavière", latitude = 47.4, longitude = 11.0, timeZone = "Europe/Berlin")).isEmpty(),
        )
    }

    @Test
    fun onlyFrenchResortsHaveABulletinMassif() {
        assertFalse(CatalogRules.problems(resort(avalancheMassif = 6)).isEmpty())
    }

    @ParameterizedTest
    @ValueSource(strings = ["CC BY-SA 4.0", "CC BY 2.0", "CC BY-SA 3.0 de", "CC0", "CC0 1.0"])
    fun freeLicencesAreAccepted(license: String) {
        assertTrue(photo(license).hasAllowedLicense)
        assertEquals(emptyList(), CatalogRules.problems(resort(photo = photo(license))))
    }

    @ParameterizedTest
    @ValueSource(strings = ["CC BY-NC-SA 4.0", "CC BY-ND 2.0", "CC BY-NC 3.0", "All rights reserved", ""])
    fun restrictedLicencesAreRefused(license: String) {
        assertFalse(photo(license).hasAllowedLicense)
        assertFalse(CatalogRules.problems(resort(photo = photo(license))).isEmpty())
    }

    @Test
    fun aPublicDomainPhotoNeedsNoDeed() {
        assertEquals(emptyList(), CatalogRules.problems(resort(photo = photo("Public domain", licenseURL = null))))
        assertFalse(CatalogRules.problems(resort(photo = photo("CC BY 4.0", licenseURL = null))).isEmpty())
    }

    // `thePhotoCreditNamesTheAuthorAndTheLicence` is the app's `resort_photo_credit` string.

    @Test
    fun bundledPhotosAreFreelyLicensed() {
        for (resort in ResortRepository.bundled().resorts) {
            resort.photo?.let { assertTrue(it.hasAllowedLicense, "${resort.id}: ${it.license}") }
        }
    }
}

/** Port of `HomeContinentTests` in `InternationalCatalogTests.swift`. */
class HomeContinentTests {
    private fun resort(id: String, country: String) = Resort(
        id = id, name = id, country = country, region = "", latitude = 0.0, longitude = 0.0,
        timeZoneIdentifier = "UTC", websiteURL = "https://example.com", webcams = emptyList(),
    )

    @Test
    fun theMapOpensOnTheUsersContinent() {
        val resorts = listOf(resort("megeve", "FR"), resort("zermatt", "CH"), resort("vail", "US"), resort("niseko", "JP"))
        assertEquals(listOf("megeve", "zermatt"), resorts.onHomeContinent("FR").map { it.id })
        assertEquals(listOf("megeve", "zermatt"), resorts.onHomeContinent(null).map { it.id })
        assertEquals(listOf("vail"), resorts.onHomeContinent("US").map { it.id })
        assertEquals(listOf("vail"), resorts.onHomeContinent("CA").map { it.id })
        assertEquals(listOf("niseko"), resorts.onHomeContinent("JP").map { it.id })
        assertEquals(listOf("niseko"), resorts.onHomeContinent("KR").map { it.id })
    }

    @Test
    fun withoutResortsThereTheMapShowsThemAll() {
        assertEquals(listOf("megeve"), listOf(resort("megeve", "FR")).onHomeContinent("US").map { it.id })
    }
}
