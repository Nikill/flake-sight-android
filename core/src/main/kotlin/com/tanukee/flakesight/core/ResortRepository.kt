package com.tanukee.flakesight.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Collator
import java.util.Locale

/**
 * Read-only access to the resort and webcam catalogue. Port of `ResortRepository`
 * in SkiPatrolKit.
 *
 * `ResortCatalog.json` is copied from the iOS repository and never edited here
 * (see IOS_SYNC.md).
 */
class ResortRepository(
    val resorts: List<Resort>,
    /** Resorts linked into one ski area ([SkiArea]), from the bundled catalogue only: a catalogue update does not carry them. */
    val skiAreas: List<SkiArea> = emptyList(),
) {

    fun resort(withId: String): Resort? = resorts.firstOrNull { it.id == withId }

    fun webcam(withId: String): Pair<Resort, Webcam>? {
        for (resort in resorts) {
            resort.webcam(withId)?.let { return resort to it }
        }
        return null
    }

    /**
     * The whole catalogue in the resort list's [order], favourites first when
     * [favoritesFirst] (both groups in that order), mixed in otherwise. Unknown
     * favourite IDs are ignored. Port of `sortedResorts`.
     *
     * Resorts are alphabetical, then ordered by the key the sort reads: nearest
     * first with a [location], most snow first (to the whole centimetre, as
     * shown) with [snow]. Without that data, or for a resort missing from
     * [snow], the order stays alphabetical, the missing ones last.
     */
    fun sortedResorts(
        order: ResortSortOrder,
        favoriteIDs: Collection<String>,
        favoritesFirst: Boolean = true,
        location: Coordinate? = null,
        snow: SnowTotals? = null,
    ): List<Resort> {
        // Accent-aware, like localizedStandardCompare: Brévent before Col, Dôme after.
        val collator = Collator.getInstance(Locale.FRENCH)
        val alphabetical = resorts.sortedWith { a, b -> collator.compare(a.name, b.name) }
        val kind = order.snowKind
        // `sortedBy` is stable, so equal keys stay alphabetical; missing totals rank below zero.
        val sorted = when {
            order == ResortSortOrder.DISTANCE && location != null -> alphabetical.sortedBy { it.distanceFrom(location) }
            kind != null && snow != null -> alphabetical.sortedBy { resort ->
                snow.amount(kind, resort.id)?.let { -DailyForecast.wholeNumber(it).toDouble() } ?: Double.POSITIVE_INFINITY
            }
            else -> alphabetical
        }
        if (!favoritesFirst) return sorted
        val (favorites, others) = sorted.partition { it.id in favoriteIDs }
        return favorites + others
    }

    /**
     * The webcam platforms in use, the one hosting the most webcams first, so the
     * About screen cannot go stale when a provider is added or dropped. Direct
     * images are not a platform: they come from each resort's own website and are
     * credited through [hasResortWebsiteWebcams]. Port of `creditedProviderTypes`.
     */
    val creditedProviderTypes: List<WebcamProviderType>
        get() = resorts.flatMap { it.webcams }.map { it.provider }.filter { it.brandName != null }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<WebcamProviderType, Int>> { it.value }.thenBy { it.key.rawValue })
            .map { it.key }

    /** `true` when at least one webcam is a plain image published by a resort. */
    val hasResortWebsiteWebcams: Boolean
        get() = resorts.any { resort -> resort.webcams.any { it.provider == WebcamProviderType.DIRECT_IMAGE } }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Decodes a catalogue in the format of `ResortCatalog.json`. */
        fun fromJson(text: String): ResortRepository =
            json.decodeFromString<ResortCatalog>(text).let { ResortRepository(it.resorts, it.skiAreas.orEmpty()) }

        /**
         * The catalogue bundled with the app. Anything shown to the user starts from
         * it without the withdrawn content ([removing], the app's `availableRepository`).
         */
        fun bundled(): ResortRepository {
            val stream = ResortRepository::class.java.getResourceAsStream("/ResortCatalog.json")
                ?: error("ResortCatalog.json is missing from the core resources")
            return fromJson(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }
    }
}

/** On-disk representation of the catalogue. */
@Serializable
internal data class ResortCatalog(
    val version: Int,
    val resorts: List<Resort>,
    val skiAreas: List<SkiArea>? = null,
)
