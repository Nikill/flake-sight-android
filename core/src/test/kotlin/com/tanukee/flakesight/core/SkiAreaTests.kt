package com.tanukee.flakesight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Port of `SkiAreaTests.swift`: resorts linked into one ski area show each
 * other's webcams and the search finds them by the area's name (iOS #154, D33).
 * `spotlightKeepsTheAreaName` waits for Spotlight's Android counterpart. Keep
 * the two files in step.
 */
class SkiAreaTests {
    private val bundled = ResortRepository.bundled()

    @Test
    fun bundledSkiAreasFollowTheRules() {
        val problems = CatalogRules.problems(bundled.skiAreas, bundled.resorts)
        assertTrue(problems.isEmpty(), problems.joinToString("; "))
        assertEquals(11, bundled.skiAreas.size)
    }

    /** The area's name lives in `skiAreas` only, not typed again by hand. */
    @Test
    fun areaNamesAreNotRepeatedInAlternateNames() {
        for (area in bundled.skiAreas) {
            for (id in area.resortIDs) {
                val resort = bundled.resort(id)!!
                assertFalse(area.name in resort.alternateNames.orEmpty(), "$id repeats ${area.name}")
            }
        }
    }

    @Test
    fun neighboursAreTheOtherResortsInTheAreaOrder() {
        val neighbours = bundled.neighbours(bundled.resort("les-saisies")!!)!!
        assertEquals("Espace Diamant", neighbours.area.name)
        assertEquals(listOf("praz-sur-arly", "crest-voland", "notre-dame-de-bellecombe"), neighbours.resorts.map { it.id })
    }

    @Test
    fun aResortOutsideEveryAreaHasNoNeighbours() {
        val resort = bundled.resort("les-7-laux")!!
        assertNull(bundled.skiArea(resort))
        assertNull(bundled.neighbours(resort))
    }

    /** A withdrawn resort, or one whose webcams are all withdrawn, is not offered; with nothing left the section goes. */
    @Test
    fun withdrawnNeighboursAreLeftOut() {
        val crestVoland = bundled.resort("crest-voland")!!
        val repository = bundled.removing(
            DisabledContent(resortIDs = setOf("praz-sur-arly"), webcamIDs = crestVoland.webcams.map { it.id }.toSet()),
        )
        assertEquals(listOf("notre-dame-de-bellecombe"), repository.neighbours(repository.resort("les-saisies")!!)?.resorts?.map { it.id })

        val arcs = bundled.resort("les-arcs")!!
        val withoutArcs = bundled.removing(DisabledContent(webcamIDs = arcs.webcams.map { it.id }.toSet()))
        assertNull(withoutArcs.neighbours(withoutArcs.resort("la-plagne")!!))
    }

    @Test
    fun catalogueUpdatesAndWithdrawalsKeepTheAreas() {
        assertEquals(bundled.skiAreas, bundled.removing(DisabledContent(resortIDs = setOf("tignes"))).skiAreas)
        val update = CatalogUpdate(appliesBefore = "99", resorts = listOf(bundled.resort("tignes")!!))
        assertEquals(bundled.skiAreas, bundled.applying(update, "1.6").skiAreas)
    }

    @Test
    fun searchFindsEveryResortOfAnAreaByItsName() {
        val names = bundled.skiAreaNamesByResort
        assertEquals(setOf("la-plagne", "les-arcs"), bundled.resorts.matching("Paradiski", names).map { it.id }.toSet())
        assertEquals(
            setOf("les-saisies", "praz-sur-arly", "crest-voland", "notre-dame-de-bellecombe"),
            bundled.resorts.matching("espace diamant", names).map { it.id }.toSet(),
        )
        assertEquals(
            setOf("courchevel", "meribel", "les-menuires", "val-thorens"),
            bundled.resorts.matching("3 vallees", names).map { it.id }.toSet(),
        )
    }

    /** Android only: the widget's webcam picker finds an area's resorts too. */
    @Test
    fun widgetPickerFindsAnAreaByItsName() {
        assertEquals(listOf("la-plagne", "les-arcs"), bundled.widgetWebcams("Paradiski").map { it.first.id }.sorted())
    }

    @Test
    fun rulesCatchBrokenAreas() {
        val resorts = bundled.resorts
        fun problems(vararg areas: SkiArea) = CatalogRules.problems(areas.toList(), resorts)
        assertTrue(problems(SkiArea("a", "A", listOf("tignes", "val-d-isere"))).isEmpty())
        assertFalse(problems(SkiArea("a", "A", listOf("tignes"))).isEmpty(), "one resort")
        assertFalse(problems(SkiArea("a", "A", listOf("tignes", "tignes"))).isEmpty(), "listed twice")
        assertFalse(problems(SkiArea("a", "A", listOf("tignes", "nowhere"))).isEmpty(), "unknown resort")
        assertFalse(problems(SkiArea("a", " ", listOf("tignes", "val-d-isere"))).isEmpty(), "no name")
        assertFalse(
            problems(SkiArea("a", "A", listOf("tignes", "val-d-isere")), SkiArea("a", "B", listOf("vars", "risoul"))).isEmpty(),
            "duplicate ID",
        )
        assertFalse(
            problems(SkiArea("a", "A", listOf("tignes", "val-d-isere")), SkiArea("b", "B", listOf("tignes", "les-arcs"))).isEmpty(),
            "a resort in two areas",
        )
    }

    @Test
    fun aCatalogueWithoutAreasStillLoads() {
        assertTrue(ResortRepository.fromJson("""{ "version": 1, "resorts": [] }""").skiAreas.isEmpty())
    }
}
