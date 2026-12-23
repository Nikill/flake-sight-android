package com.tanukee.flakesight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Android only: the flat map and the relief are two maps here. */
class MapReliefTests {
    @Test
    fun rangeShowsTheSameHeightAsTheFlatMap() {
        // Zoom 10 at 45° north: 108.1 m per dp, so 600 dp show 64.9 km, seen from 102.9 km at 35°.
        assertEquals(102_900.0, MapRelief.range(zoom = 10.0, latitude = 45.0, viewportHeightDp = 600.0), 100.0)
    }

    @Test
    fun oneZoomLevelHalvesTheRange() {
        val far = MapRelief.range(zoom = 9.0, latitude = 45.0, viewportHeightDp = 600.0)
        val near = MapRelief.range(zoom = 10.0, latitude = 45.0, viewportHeightDp = 600.0)
        assertEquals(far / 2, near, 0.001)
    }

    @Test
    fun goingTo3DAndBackKeepsTheZoom() {
        for (zoom in listOf(5.0, 8.5, 13.0)) {
            val range = MapRelief.range(zoom, latitude = 45.9, viewportHeightDp = 700.0)
            assertEquals(zoom, MapRelief.zoom(range, latitude = 45.9, viewportHeightDp = 700.0), 0.0001)
        }
    }

    @Test
    fun rangeStaysOutsideTheMountainsAndNearTheGlobe() {
        assertEquals(MapRelief.MINIMUM_RANGE_METRES, MapRelief.range(zoom = 21.0, latitude = 45.0, viewportHeightDp = 600.0))
        assertEquals(MapRelief.MAXIMUM_RANGE_METRES, MapRelief.range(zoom = 0.0, latitude = 45.0, viewportHeightDp = 600.0))
        assertTrue(MapRelief.zoom(range = 0.0, latitude = 45.0, viewportHeightDp = 600.0).isFinite())
    }
}
