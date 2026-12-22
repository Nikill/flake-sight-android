package com.tanukee.flakesight.core

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The resort search forgives accents, spaces, punctuation, half-typed words
 * and, when nothing else matches, a typo or two. Port of `ResortSearchTests.swift`.
 */
class ResortSearchTests {
    private val resorts = ResortRepository.bundled().resorts

    private fun search(query: String) = resorts.matching(query).map { it.id }

    private val isere = setOf(
        "les-7-laux", "alpe-d-huez", "les-deux-alpes", "chamrousse", "villard-de-lans", "le-collet-d-allevard",
        "lans-en-vercors", "autrans-meaudre", "alpe-du-grand-serre", "gresse-en-vercors", "saint-pierre-de-chartreuse",
        "col-de-marcieu",
    )

    @Test
    fun textIsFoldedAndCutIntoWords() {
        val text = SearchText("  Val d’Isère-VILLAGE ")
        assertEquals(listOf("val", "d", "isere", "village"), text.words)
        assertEquals("valdiserevillage", text.compact)
        assertTrue(SearchText(" ' - ").isEmpty)
    }

    /** "Val m" offers Valmorel and Valmeinier before anything else. */
    @Test
    fun aPartialWordFindsTheNamesItStarts() {
        assertEquals(setOf("valmorel", "valmeinier"), search("Val m").take(2).toSet())
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = ';',
        value = [
            "Val meinier; valmeinier", "valmeinier; valmeinier", "Val d'iser; val-d-isere",
            "VAL D ISERE; val-d-isere", "val-d'isère; val-d-isere", "alpe dhuez; alpe-d-huez",
        ],
    )
    fun spacesAccentsAndPunctuationDoNotMatter(query: String, expectedId: String) {
        assertEquals(expectedId, search(query).first())
    }

    @Test
    fun aRegionWithoutItsAccentFindsItsResorts() {
        assertTrue(search("Isere").toSet().containsAll(isere))
    }

    /** "jsere" matches nothing as typed, so a typo is allowed. */
    @Test
    fun aTypoIsForgivenWhenNothingElseMatches() {
        assertTrue(search("jsere").toSet().containsAll(isere))
        assertEquals(listOf("courchevel"), search("courchvel"))
        assertEquals(listOf("valmorel"), search("valmorell"))
        assertEquals(listOf("chamrousse"), search("chamrouse"))
    }

    /** Two typos are tried only when one finds nothing: "chamrouse" is also two letters away from Champoussin, a village of Champéry. */
    @Test
    fun theClosestTypoWins() {
        val champery = ResortRepository.bundled().resorts.first { it.id == "champery" }
        assertEquals(ResortSearch.Rank.TYPO, ResortSearch.rank(champery, SearchText("chamrouse"), typos = 2))
        assertEquals(null, ResortSearch.rank(champery, SearchText("chamrouse"), typos = 1))
        assertEquals(listOf("chamrousse"), search("chamrouxe"))
    }

    /** A query that matches as typed shows no near miss beside it. */
    @Test
    fun typosAreNotOfferedBesideExactMatches() {
        assertEquals(listOf("tignes"), search("tignes"))
    }

    /** Under four letters any word would be a near miss. */
    @Test
    fun shortQueriesAllowNoTypo() {
        assertTrue(search("xqz").isEmpty())
        assertEquals(0, ResortSearch.typoTolerance(SearchText("abc")))
        assertEquals(1, ResortSearch.typoTolerance(SearchText("abcd")))
        assertEquals(2, ResortSearch.typoTolerance(SearchText("abcdefgh")))
    }

    @Test
    fun nearMissesAreMeasuredFromTheStartOfAWord() {
        fun starts(typed: String, text: String, tolerance: Int) =
            ResortSearch.almostStarts(typed.codePoints().toArray(), SearchText(text), tolerance)
        assertTrue(starts("jsere", "Isère", 1))
        assertTrue(starts("courchvel", "Courchevel 1850", 2))
        assertTrue(starts("tgines", "Tignes", 1))
        assertFalse(starts("ezhu", "Alpe d'Huez", 1))
        assertTrue(starts("isere", "Val d'Isère", 1))
        assertFalse(starts("jxere", "Isère", 1))
    }

    /** Resorts whose name starts with the query come first, then those whose other name does, then the rest. */
    @Test
    fun namesComeBeforeOtherMatches() {
        val results = search("val")
        // In the catalogue, the IDs of the resorts named Val... start with "val".
        val named = results.filter { it.startsWith("val") }
        assertTrue(named.size >= 9)
        assertEquals(named, results.take(named.size))
        // Chamonix is found by another name (Vallée de Chamonix), after them.
        assertTrue(results.size > named.size)
    }

    @Test
    fun anEmptyQueryKeepsEverythingInOrder() {
        assertEquals(resorts.map { it.id }, resorts.matching(" ' ").map { it.id })
    }
}
