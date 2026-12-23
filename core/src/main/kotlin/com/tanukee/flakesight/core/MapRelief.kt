package com.tanukee.flakesight.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.tan

/**
 * Carries the view between the flat map, which counts in zoom levels, and the
 * 3D one, which counts in metres from the camera to the point it looks at.
 * Android only: Apple Maps tilts one map, Google has one SDK for each.
 */
object MapRelief {
    /** The camera's angle from the vertical when the relief opens: enough to see it, short of the horizon. */
    const val TILT_DEGREES = 60.0

    /** How close the relief opens on a selected resort: the whole mountain rather than the village. */
    const val RESORT_RANGE_METRES = 12_000.0

    /** Nearer, the camera could open inside a mountain. */
    const val MINIMUM_RANGE_METRES = 1_000.0

    /** Farther, the 3D map would open on empty space around the globe. */
    const val MAXIMUM_RANGE_METRES = 10_000_000.0

    /** The 3D camera's vertical field of view, the default of Google's 3D maps. */
    private const val FIELD_OF_VIEW_DEGREES = 35.0

    /** Google Maps at zoom 0: the equator across 256 dp. */
    private const val METRES_PER_DP_AT_ZOOM_ZERO = 156_543.034

    /** The distance from which the 3D camera sees the height the flat map shows at [zoom]. */
    fun range(zoom: Double, latitude: Double, viewportHeightDp: Double): Double {
        val metres = metresPerDp(latitude) / 2.0.pow(zoom) * viewportHeightDp
        return (metres / 2 / HALF_VIEW).coerceIn(MINIMUM_RANGE_METRES, MAXIMUM_RANGE_METRES)
    }

    /** The zoom at which the flat map shows the height seen from [range] metres. The inverse of [range]. */
    fun zoom(range: Double, latitude: Double, viewportHeightDp: Double): Double {
        val metres = range.coerceIn(MINIMUM_RANGE_METRES, MAXIMUM_RANGE_METRES) * 2 * HALF_VIEW
        return log2(metresPerDp(latitude) * viewportHeightDp / metres)
    }

    private fun metresPerDp(latitude: Double) = METRES_PER_DP_AT_ZOOM_ZERO * cos(latitude * PI / 180)

    private val HALF_VIEW = tan(FIELD_OF_VIEW_DEGREES / 2 * PI / 180)
}
