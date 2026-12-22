package com.tanukee.flakesight.core

import java.util.Locale

/**
 * The web radar map a resort's "Precipitation Radar" link opens, in a Custom
 * Tab: Windy's radar layer, framed on the resort. Port of `PrecipitationRadar`.
 *
 * A link only, for now: no radar image is shown in the app, so no licence
 * applies. Windy covers every country of the catalogue and takes the position
 * in its address. The address carries the resort's coordinates, never the
 * user's.
 */
object PrecipitationRadar {
    /** Zoom of the map: a valley and its neighbours, enough to see showers coming. */
    internal const val ZOOM = 9

    /** Windy's radar layer centred on [latitude], [longitude]. */
    fun webURL(latitude: Double, longitude: Double): String {
        val position = listOf(latitude, longitude).joinToString(",") { String.format(Locale.ROOT, "%.3f", it) }
        // Windy's address form is `?layer,latitude,longitude,zoom`.
        return "https://www.windy.com/?radar,$position,$ZOOM"
    }

    /** The radar framed on [resort]. */
    fun webURL(resort: Resort): String = webURL(resort.latitude, resort.longitude)
}
