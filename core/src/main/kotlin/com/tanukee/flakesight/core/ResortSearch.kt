package com.tanukee.flakesight.core

import java.text.Normalizer
import java.util.Locale

/**
 * Text as the resort search compares it: lower case, without accents, cut into
 * words at spaces, apostrophes, hyphens and any other punctuation, so
 * "Val d'Isère", "val d isere" and "VAL-D-ISERE" read the same. Port of
 * `SearchText`.
 */
class SearchText(text: String) {
    /** "val", "d", "isere". */
    val words: List<String>

    /** The words run together, "valdisere", so "Val meinier" finds Valmeinier. */
    val compact: String

    init {
        val folded = MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFKD), "").lowercase(Locale.ROOT)
        val words = mutableListOf<String>()
        val word = StringBuilder()
        var index = 0
        while (index < folded.length) {
            val codePoint = folded.codePointAt(index)
            if (Character.isLetterOrDigit(codePoint)) {
                word.appendCodePoint(codePoint)
            } else if (word.isNotEmpty()) {
                words += word.toString()
                word.clear()
            }
            index += Character.charCount(codePoint)
        }
        if (word.isNotEmpty()) words += word.toString()
        this.words = words
        compact = words.joinToString("")
    }

    val isEmpty: Boolean
        get() = words.isEmpty()

    private companion object {
        val MARKS = Regex("\\p{Mn}+")
    }
}

/**
 * The search of the resort list: what a query finds and in which order. Port of
 * `ResortSearch`.
 *
 * A resort matches when the query, run together, is part of one of its names,
 * its region or a webcam's name ("Val meinier", "isere"), or when each word of
 * the query starts a word of the same field ("val m"). Only when nothing matches
 * that way does it allow typos, one letter in four to seven, two from eight
 * ("jsere", "courchvel"), so a typo never buries what the user typed right.
 * Resorts whose name starts with the query come first, then those whose other
 * name does, then the rest; within each group the list keeps its order.
 */
object ResortSearch {
    /** How well a resort matches, best first. */
    internal enum class Rank {
        /** The resort's name starts with the query. */
        NAME,

        /** One of its other names starts with the query. */
        ALTERNATE_NAME,

        /** The query is somewhere in a name, the region or a webcam's name. */
        ELSEWHERE,

        /** Only with a typo or two. */
        TYPO,
    }

    /**
     * [resorts] that match [searchText], the best matches first and in the given
     * order within each rank. Everything, in order, for an empty query.
     */
    fun results(resorts: Iterable<Resort>, searchText: String, otherNames: Map<String, List<String>> = emptyMap()): List<Resort> {
        val all = resorts.toList()
        val query = SearchText(searchText)
        if (query.isEmpty) return all
        fun ranked(typos: Int) = all.mapNotNull { resort ->
            rank(resort, query, otherNames[resort.id].orEmpty(), typos = typos)?.let { resort to it }
        }
        // As typed, then one typo, then two: the closest matches only.
        var found = ranked(typos = 0)
        for (typos in 1..typoTolerance(query)) {
            if (found.isNotEmpty()) break
            found = ranked(typos)
        }
        // `sortedBy` is stable, so each rank keeps the list's order.
        return found.sortedBy { it.second }.map { it.first }
    }

    /** How [resort] matches [query] with at most [typos] typos, `null` when it does not. */
    internal fun rank(
        resort: Resort,
        query: SearchText,
        otherNames: List<String> = emptyList(),
        includingWebcams: Boolean = true,
        typos: Int,
    ): Rank? {
        val name = SearchText(resort.name)
        val alternateNames = (resort.alternateNames.orEmpty() + otherNames).map(::SearchText)
        if (name.compact.startsWith(query.compact)) return Rank.NAME
        if (alternateNames.any { it.compact.startsWith(query.compact) }) return Rank.ALTERNATE_NAME
        val fields = listOf(name) + alternateNames + SearchText(resort.region) +
            (if (includingWebcams) resort.webcams.map { SearchText(it.name) } else emptyList())
        if (fields.any { matches(query, it) }) return Rank.ELSEWHERE
        if (typos <= 0) return null
        val typed = query.compact.codePoints().toArray()
        return if (fields.any { almostStarts(typed, it, typos) }) Rank.TYPO else null
    }

    /** The query is part of the field once both are run together, or each of its words starts a word of the field. */
    internal fun matches(query: SearchText, field: SearchText): Boolean {
        if (field.compact.contains(query.compact)) return true
        return query.words.all { typed -> field.words.any { it.startsWith(typed) } }
    }

    /** Typos allowed: none under four letters, where any word would match, one up to seven, two beyond. */
    internal fun typoTolerance(query: SearchText): Int {
        val letters = query.compact.codePointCount(0, query.compact.length)
        return when {
            letters < 4 -> 0
            letters < 8 -> 1
            else -> 2
        }
    }

    /**
     * Whether, from the start of one of the field's words, the field reads as
     * [typed] with at most [tolerance] letters added, left out, changed or
     * swapped with the next.
     */
    internal fun almostStarts(typed: IntArray, field: SearchText, tolerance: Int): Boolean {
        val letters = field.compact.codePoints().toArray()
        var start = 0
        for (word in field.words) {
            if (startsAlmostLike(typed, letters.copyOfRange(start, letters.size), tolerance)) return true
            start += word.codePointCount(0, word.length)
        }
        return false
    }

    /**
     * Whether some beginning of [text] is within [tolerance] edits of [typed]
     * (optimal string alignment distance: insertion, deletion, substitution,
     * transposition of neighbours). One row per letter of [text], so every
     * beginning is measured in a single pass.
     */
    internal fun startsAlmostLike(typed: IntArray, text: IntArray, tolerance: Int): Boolean {
        val rows = minOf(text.size, typed.size + tolerance)
        if (typed.isEmpty() || rows < maxOf(1, typed.size - tolerance)) return false
        var beforePrevious = IntArray(typed.size + 1)
        var previous = IntArray(typed.size + 1) { it }
        var current = IntArray(typed.size + 1)
        for (row in 1..rows) {
            current[0] = row
            for (column in 1..typed.size) {
                val cost = if (text[row - 1] == typed[column - 1]) 0 else 1
                var distance = minOf(previous[column] + 1, current[column - 1] + 1, previous[column - 1] + cost)
                if (row > 1 && column > 1 && text[row - 1] == typed[column - 2] && text[row - 2] == typed[column - 1]) {
                    distance = minOf(distance, beforePrevious[column - 2] + 1)
                }
                current[column] = distance
            }
            if (row >= typed.size - tolerance && current[typed.size] <= tolerance) return true
            val recycled = beforePrevious
            beforePrevious = previous
            previous = current
            current = recycled
        }
        return false
    }
}

/** The resorts the search finds, best matches first; see [ResortSearch]. */
fun Iterable<Resort>.matching(searchText: String, otherNames: Map<String, List<String>> = emptyMap()): List<Resort> =
    ResortSearch.results(this, searchText, otherNames)
