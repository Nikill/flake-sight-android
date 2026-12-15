package com.tanukee.flakesight.core

import kotlinx.serialization.Serializable

/**
 * Resorts linked by lifts and pistes into one ski area, each still a resort of
 * its own in the catalogue: Espace Diamant (Les Saisies, Praz-sur-Arly,
 * Crest-Voland Cohennoz, Notre-Dame-de-Bellecombe), Paradiski (La Plagne, Les
 * Arcs). A resort's screen shows a webcam of each other resort of its area, and
 * the search finds every resort of an area by the area's name. Port of `SkiArea`.
 *
 * A village with no resort of its own (Champagny for La Plagne) is not a
 * member: it is one of its resort's `alternateNames` (decision D18).
 */
@Serializable
data class SkiArea(
    /** Stable slug: `espace-diamant`, `paradiski`. */
    val id: String,
    /** Display name: "Espace Diamant", "Les 3 Vallées". */
    val name: String,
    /** The member resorts, in the order their webcams are shown. */
    val resortIDs: List<String>,
)

/** The other resorts of a resort's ski area that have a webcam to show, in the area's order. */
data class SkiAreaNeighbours(val area: SkiArea, val resorts: List<Resort>)

/** The ski area [resort] belongs to, if any. */
fun ResortRepository.skiArea(of: Resort): SkiArea? = skiAreas.firstOrNull { of.id in it.resortIDs }

/**
 * The other resorts of [of]'s ski area, in the area's order, among those of this
 * repository: a withdrawn or unknown resort is skipped, and so is one without a
 * webcam (none catalogued, or all withdrawn). `null` when nothing is left to show.
 */
fun ResortRepository.neighbours(of: Resort): SkiAreaNeighbours? {
    val area = skiArea(of) ?: return null
    val others = area.resortIDs.filter { it != of.id }.mapNotNull(::resort).filter { it.webcams.isNotEmpty() }
    return if (others.isEmpty()) null else SkiAreaNeighbours(area, others)
}

/** The names of the ski area of each resort, for the search. */
val ResortRepository.skiAreaNamesByResort: Map<String, List<String>>
    get() {
        val names = mutableMapOf<String, MutableList<String>>()
        for (area in skiAreas) for (id in area.resortIDs) names.getOrPut(id) { mutableListOf() }.add(area.name)
        return names
    }
