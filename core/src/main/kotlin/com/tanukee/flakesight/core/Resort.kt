package com.tanukee.flakesight.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A ski resort and the webcams it exposes. Port of `Resort` in SkiPatrolKit.
 *
 * Static catalogue data: user state such as favourites is stored separately and
 * keyed by [id], so the catalogue can be replaced without losing user choices.
 */
@Serializable
data class Resort(
    /** Stable slug, e.g. `"les-saisies"`. Used in deep links. */
    val id: String,
    val name: String,
    /** ISO 3166-1 alpha-2 country code, one of [CatalogRules.countries]: `"FR"`, `"CH"`, `"US"`. */
    val country: String,
    val region: String,
    val latitude: Double,
    val longitude: Double,
    /** IANA time zone of the resort. Webcam providers usually stamp images in local time. */
    val timeZoneIdentifier: String,
    val websiteURL: String,
    /** Official page listing the resort's webcams. */
    val webcamsPageURL: String? = null,
    /** Other names people search for, e.g. `"Sept Laux"` for Les 7 Laux. */
    val alternateNames: List<String>? = null,
    /** Altitude in metres of the main base the resort markets. */
    val villageAltitude: Int? = null,
    /** Altitude in metres of the highest lift-served point. */
    val summitAltitude: Int? = null,
    /** Météo-France avalanche bulletin massif the resort centre lies in. */
    val avalancheMassif: Int? = null,
    /** The car park drivers are sent to; absent when none is catalogued. */
    val parking: Parking? = null,
    /** The season dates the resort announced; absent when none is published. */
    val season: ResortSeason? = null,
    /**
     * The resort's YouTube live stream, as its channel's `/live` address
     * (`https://www.youtube.com/@lesgetsTV/live`), which always leads to the
     * stream under way. Only ever opened in YouTube: it has no image or capture
     * time the app could show (decision D19). Absent for most resorts.
     */
    val liveVideoURL: String? = null,
    /**
     * A freely licensed photo shown at the top of the resort screen when it has
     * no webcam, credited beside it (decision D28). Absent for most resorts with
     * a webcam.
     */
    val photo: ResortPhoto? = null,
    /**
     * Bulletins written for the valley by local forecasters, linked from the
     * resort screen and never reproduced (decision D31). Absent for most resorts.
     */
    val localForecasts: List<LocalForecast>? = null,
    val webcams: List<Webcam>,
) {
    val timeZone: ZoneId
        get() = runCatching { ZoneId.of(timeZoneIdentifier) }.getOrDefault(ZoneId.systemDefault())

    /**
     * Whether the search finds the resort by its names, region or (optionally)
     * webcam names, ignoring case, accents, spaces and punctuation, so "bisanne"
     * finds Les Saisies and "Val meinier" Valmeinier. Typos are left to
     * [matching] on the whole catalogue, which only allows them when nothing
     * matches as typed.
     */
    fun matches(searchText: String, includingWebcams: Boolean = true, otherNames: List<String> = emptyList()): Boolean {
        val query = SearchText(searchText)
        if (query.isEmpty) return true
        return ResortSearch.rank(this, query, otherNames, includingWebcams, typos = 0) != null
    }

    /** Straight-line distance in metres from a point to the resort centre. */
    fun distanceFrom(latitude: Double, longitude: Double): Double =
        Geo.distanceMetres(this.latitude, this.longitude, latitude, longitude)

    /** Straight-line distance in metres from [location] to the resort centre. */
    fun distanceFrom(location: Coordinate): Double = distanceFrom(location.latitude, location.longitude)

    /** Where driving directions lead: the car park when catalogued, else the resort centre. */
    val drivingDestination: Pair<Double, Double>
        get() = parking?.let { it.latitude to it.longitude } ?: (latitude to longitude)

    fun webcam(withId: String): Webcam? = webcams.firstOrNull { it.id == withId }
}

/** A position, such as the user's: what `CLLocation` gives the iOS sorts. */
data class Coordinate(val latitude: Double, val longitude: Double)

/**
 * The [count] resorts whose centres are closest to [location], nearest first
 * (fewer when there are not enough). The map opens framed on them and the user.
 */
fun Iterable<Resort>.nearest(count: Int, location: Coordinate): List<Resort> =
    sortedBy { it.distanceFrom(location) }.take(maxOf(count, 0))

/**
 * How far around [location], in metres, the map shows when the user asks for
 * their position: enough for the five nearest resorts, with a margin. Resorts
 * beyond 100 km don't widen it, except the nearest one, so that at least one
 * always shows; and it never goes under 15 km, so the valleys around stay in
 * view among close resorts. `null` without resorts, or when the nearest is over
 * 1,000 km away. Port of `mapRadius(around:)` (iOS #208).
 */
fun Iterable<Resort>.mapRadius(location: Coordinate): Double? {
    val distances = nearest(5, location).map { it.distanceFrom(location) }
    val closest = distances.firstOrNull() ?: return null
    if (closest > 1_000_000) return null
    val reach = maxOf(closest, minOf(distances.last(), 100_000.0))
    return maxOf(reach * 1.2, 15_000.0)
}

/**
 * The resorts the map opens on before the user's position is known: those of
 * North America for someone whose region is the United States or Canada, those
 * of East Asia for someone in Japan, Korea, China, Taiwan or Hong Kong, the
 * European ones for everyone else. Framing every resort would show an ocean
 * between clusters of pins. Port of `onHomeContinent(regionCode:)`.
 */
fun Iterable<Resort>.onHomeContinent(regionCode: String?): List<Resort> {
    val home = HomeContinent.of(regionCode)
    val resorts = filter { HomeContinent.of(it.country) == home }
    return resorts.ifEmpty { toList() }
}

/** The clusters of resorts the map can open on. Port of `HomeContinent`. */
internal enum class HomeContinent {
    EUROPE, NORTH_AMERICA, EAST_ASIA;

    companion object {
        fun of(regionCode: String?): HomeContinent = when (regionCode) {
            "US", "CA" -> NORTH_AMERICA
            "JP", "KR", "CN", "TW", "HK" -> EAST_ASIA
            else -> EUROPE
        }
    }
}

/**
 * A freely licensed photo of the resort, shown at the top of its screen when it
 * has no webcam (decision D28). Taken from Wikimedia Commons under a licence that
 * allows reuse in an app without asking: Creative Commons BY or BY-SA, CC0 or the
 * public domain. The author, the licence and the file's page are shown beside it.
 * Port of `ResortPhoto`; the credit sentence is the app's.
 */
@Serializable
data class ResortPhoto(
    /** A Commons thumbnail about 1 280 px wide (`https://upload.wikimedia.org/...`). */
    val imageURL: String,
    /** As the file page credits them: "Jane Doe". */
    val author: String,
    /** Short name of the licence as Commons writes it: "CC BY-SA 4.0", "CC0", "Public domain". */
    val license: String,
    /** The licence's deed, absent for the public domain. */
    val licenseURL: String? = null,
    /** The file's page on Commons, where the licence was read. */
    val sourceURL: String,
) {
    /**
     * Whether [license] is one the app may show: BY or BY-SA at any version, CC0
     * or the public domain. NC and ND are refused. "CC BY-SA 3.0 de" is checked
     * as "CC BY-SA": the version and the port do not matter.
     */
    val hasAllowedLicense: Boolean
        get() {
            val family = license.split(" ").filter { it.isNotEmpty() }
                .takeWhile { it.first().isDigit().not() }
                .joinToString(" ")
            return family in ALLOWED_LICENSE_FAMILIES
        }

    companion object {
        internal val ALLOWED_LICENSE_FAMILIES = setOf("CC BY", "CC BY-SA", "CC0", "Public domain")
    }
}

/**
 * A forecast written for the resort's valley by a local forecaster, which the
 * resort screen links to beside the Open-Meteo forecast (decision D31). Only ever
 * a link: the app shows none of its text. Port of `LocalForecast`.
 */
@Serializable
data class LocalForecast(
    /** As the publisher names itself, e.g. "Météo Chamonix". Not translated. */
    val name: String,
    /** The bulletin's page, always https. */
    val url: String,
)

/** A car park drivers can be sent to. */
@Serializable
data class Parking(
    val latitude: Double,
    val longitude: Double,
    /** As signposted, e.g. "Parking du Chozal". Absent when it has no name. */
    val name: String? = null,
)

/**
 * The winter season dates a resort announced, as catalogued. Days are written
 * `"2026-12-12"` in the JSON and are days in the resort's time zone.
 */
@Serializable
data class ResortSeason(
    @Serializable(with = LocalDateSerializer::class) val opening: LocalDate,
    @Serializable(with = LocalDateSerializer::class) val closing: LocalDate? = null,
    val sourceURL: String,
) {
    /**
     * Where the season stands on a given day. The catalogue ships with the app, so a
     * postponed opening is not followed until the next release: the app words this as
     * "planned", never "open". Port of `ResortSeason.Phase`; the sentences are the app's.
     */
    sealed interface Phase {
        /** Before the opening day. */
        data class Upcoming(val opening: LocalDate) : Phase

        /** From the opening day to the closing day included. */
        data class Running(val closing: LocalDate?) : Phase

        /** After the closing day. */
        data class Ended(val closing: LocalDate) : Phase
    }

    /** The phase on the day [now] falls on in the resort's time [zone]. */
    fun phase(now: Instant, zone: ZoneId): Phase {
        // Not `LocalDate.ofInstant`, which Android only has from API 34.
        val today = now.atZone(zone).toLocalDate()
        return when {
            today < opening -> Phase.Upcoming(opening)
            closing != null && closing < today -> Phase.Ended(closing)
            else -> Phase.Running(closing)
        }
    }
}

internal object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
}
