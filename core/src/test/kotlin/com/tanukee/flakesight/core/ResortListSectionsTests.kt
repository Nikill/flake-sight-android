package com.tanukee.flakesight.core

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The resort list grouped by country, the user's first. Port of `ResortListSectionsTests.swift`. */
class ResortListSectionsTests {
    private fun resort(id: String, country: String, latitude: Double, longitude: Double) = Resort(
        id = id, name = id, country = country, region = "R", latitude = latitude, longitude = longitude,
        timeZoneIdentifier = "UTC", websiteURL = "https://example.com", webcams = emptyList(),
    )

    private val chamonix = resort("chamonix", "FR", 45.92, 6.87)
    private val courmayeur = resort("courmayeur", "IT", 45.79, 6.97)
    private val zermatt = resort("zermatt", "CH", 46.02, 7.75)
    private val megeve = resort("megeve", "FR", 45.86, 6.62)
    private val vail = resort("vail", "US", 39.64, -106.37)
    private val names = mapOf("FR" to "France", "IT" to "Italie", "CH" to "Suisse", "US" to "États-Unis")
    private val resorts = listOf(chamonix, courmayeur, megeve, vail, zermatt)

    private fun layout(favorites: List<String> = emptyList(), first: Boolean = true, userCountry: String?): List<String> =
        ResortListSection.byCountry(resorts, favorites, first, userCountry, Locale.FRENCH) { names[it] ?: it }.map { section ->
            val title = when (val kind = section.kind) {
                ResortListSection.Kind.Favorites -> "★"
                is ResortListSection.Kind.Country -> kind.code
                ResortListSection.Kind.All -> "all"
            }
            "$title: " + section.resorts.joinToString(",") { it.id }
        }

    @Test
    fun theUsersCountryComesFirstThenTheOthersByName() {
        assertEquals(listOf("CH: zermatt", "US: vail", "FR: chamonix,megeve", "IT: courmayeur"), layout(userCountry = "CH"))
    }

    @Test
    fun withoutACountryTheSectionsAreAlphabetical() {
        assertEquals(listOf("US: vail", "FR: chamonix,megeve", "IT: courmayeur", "CH: zermatt"), layout(userCountry = null))
    }

    @Test
    fun eachSectionKeepsTheChosenOrder() {
        val sections = ResortListSection.byCountry(listOf(megeve, zermatt, chamonix), emptyList(), true, "FR")
        assertEquals(listOf("megeve", "chamonix"), sections.first().resorts.map { it.id })
    }

    @Test
    fun favouritesOnTopGetTheirOwnSectionWhateverTheirCountry() {
        assertEquals(
            listOf("★: megeve,zermatt", "FR: chamonix", "US: vail", "IT: courmayeur"),
            layout(listOf("zermatt", "megeve"), userCountry = "FR"),
        )
        assertEquals(
            listOf("FR: chamonix,megeve", "US: vail", "IT: courmayeur", "CH: zermatt"),
            layout(listOf("zermatt"), first = false, userCountry = "FR"),
        )
    }

    @Test
    fun aCountryLeftEmptyByTheFavouritesHasNoSection() {
        assertFalse(layout(listOf("vail"), userCountry = "FR").any { it.startsWith("US") })
    }

    @Test
    fun theNearestResortNearbyGivesTheCountry() {
        assertEquals("IT", ResortListSection.userCountry(resorts, Coordinate(45.80, 6.96), "FR"))
    }

    @Test
    fun farFromAnyResortTheDeviceRegionCounts() {
        assertEquals("FR", ResortListSection.userCountry(resorts, Coordinate(48.86, 2.35), "FR"))
        assertEquals("US", ResortListSection.userCountry(resorts, null, "us"))
    }

    @Test
    fun aRegionWithoutResortsPutsNoCountryFirst() {
        assertNull(ResortListSection.userCountry(resorts, null, "BE"))
        assertNull(ResortListSection.userCountry(resorts, null, null))
    }

    @Test
    fun searchesAndTheDistanceSortAreNotGrouped() {
        assertTrue(ResortListSection.groupsByCountry(ResortSortOrder.NAME, ""))
        assertTrue(ResortListSection.groupsByCountry(ResortSortOrder.RECENT_SNOW, " "))
        assertFalse(ResortListSection.groupsByCountry(ResortSortOrder.NAME, "val"))
        assertFalse(ResortListSection.groupsByCountry(ResortSortOrder.DISTANCE, ""))
    }
}
