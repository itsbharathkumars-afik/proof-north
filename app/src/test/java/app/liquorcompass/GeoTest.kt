package app.liquorcompass

import app.liquorcompass.util.Geo
import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {
    @Test fun oneDegreeOfLongitudeAtEquator() {
        assertEquals(111_195.0, Geo.distanceMeters(0.0, 0.0, 0.0, 1.0), 1.0)
    }

    @Test fun knownCityDistance() {
        // Bengaluru (MG Road) to Mysuru Palace, ~ 128 km great-circle.
        val d = Geo.distanceMeters(12.9756, 77.6066, 12.3052, 76.6552)
        assertEquals(127_000.0, d, 3_000.0)
    }

    @Test fun cardinalBearings() {
        assertEquals(0.0, Geo.initialBearing(0.0, 0.0, 1.0, 0.0), 1e-9)
        assertEquals(90.0, Geo.initialBearing(0.0, 0.0, 0.0, 1.0), 1e-9)
        assertEquals(180.0, Geo.initialBearing(0.0, 0.0, -1.0, 0.0), 1e-9)
        assertEquals(270.0, Geo.initialBearing(0.0, 0.0, 0.0, -1.0), 1e-9)
    }

    @Test fun angleDiffWrapsAroundNorth() {
        assertEquals(20f, Geo.angleDiff(10f, 350f), 1e-4f)
        assertEquals(-20f, Geo.angleDiff(350f, 10f), 1e-4f)
        assertEquals(180f, Geo.angleDiff(180f, 0f), 1e-4f)
    }

    @Test fun cardinalLabels() {
        assertEquals("N", Geo.cardinal(0f))
        assertEquals("N", Geo.cardinal(350f))
        assertEquals("NE", Geo.cardinal(45f))
        assertEquals("S", Geo.cardinal(200f))
        assertEquals("NW", Geo.cardinal(-45f))
    }
}
