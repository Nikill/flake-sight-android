package com.tanukee.flakesight.core

import java.text.Collator
import java.util.Locale

/**
 * A block of the resort list: the favourites, the resorts of one country, or
 * the whole list when it is not grouped. Port of `ResortListSection`
 * (iOS #174); the titles are the app's.
 */
data class ResortListSection(val kind: Kind, val resorts: List<Resort>) {
    sealed interface Kind {
        /** The favourites, whatever their country, when "Favourites on Top" is on. */
        data object Favorites : Kind

        /** The resorts of one country, by ISO 3166-1 alpha-2 code (`"FR"`). */
        data class Country(val code: String) : Kind

        /** The list in one block: during a search or sorted by distance. */
        data object All : Kind
    }

    companion object {
        /**
         * How far the nearest resort may be, in metres, for its country to count
         * as the user's: beyond, the position says little about the country.
         */
        const val NEARBY_RESORT_RADIUS = 50_000.0

        /**
         * Whether the list is cut into one section per country. Not during a
         * search, whose best matches come first whatever their country, nor sorted
         * by distance, where a resort across the border must stay among the nearest.
         */
        fun groupsByCountry(order: ResortSortOrder, searchText: String): Boolean =
            order != ResortSortOrder.DISTANCE && searchText.isBlank()

        /**
         * The country the user is in, worked out on the device without sending the
         * position anywhere: the country of the nearest resort when one lies within
         * [NEARBY_RESORT_RADIUS] of a known position, otherwise the region set on the
         * device when the catalogue has resorts there, otherwise `null`.
         */
        fun userCountry(resorts: Iterable<Resort>, location: Coordinate?, regionCode: String?): String? {
            val all = resorts.toList()
            if (location != null) {
                val nearest = all.nearest(1, location).firstOrNull()
                if (nearest != null && nearest.distanceFrom(location) <= NEARBY_RESORT_RADIUS) return nearest.country
            }
            val region = regionCode?.uppercase(Locale.ROOT) ?: return null
            return region.takeIf { code -> all.any { it.country == code } }
        }

        /**
         * The list's sections when grouped by country: the favourites first when
         * [favoritesFirst], then one section per country, the user's first and the
         * others in the alphabetical order of their names in the user's language.
         * Each section keeps the order of [resorts] (the chosen sort).
         */
        fun byCountry(
            resorts: List<Resort>,
            favoriteIDs: Iterable<String>,
            favoritesFirst: Boolean,
            userCountry: String?,
            locale: Locale = Locale.getDefault(),
            countryName: (String) -> String = { code -> runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(locale) }.getOrDefault(code) },
        ): List<ResortListSection> {
            val sections = mutableListOf<ResortListSection>()
            var others = resorts
            if (favoritesFirst) {
                val favorites = favoriteIDs.toSet()
                val favoriteResorts = resorts.filter { it.id in favorites }
                if (favoriteResorts.isNotEmpty()) {
                    sections += ResortListSection(Kind.Favorites, favoriteResorts)
                    others = resorts.filter { it.id !in favorites }
                }
            }
            val byCountry = others.groupBy { it.country }
            val collator = Collator.getInstance(locale)
            val countries = byCountry.keys.sortedWith(
                compareBy<String> { it != userCountry }.thenComparator { a, b -> collator.compare(countryName(a), countryName(b)) },
            )
            for (country in countries) sections += ResortListSection(Kind.Country(country), byCountry.getValue(country))
            return sections
        }
    }
}
