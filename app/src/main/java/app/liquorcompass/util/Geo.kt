package app.liquorcompass.util

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Great-circle math. Everything here is pure and works offline. */
object Geo {
    private const val EARTH_RADIUS_M = 6_371_008.8
    private val CARDINALS = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    /** Haversine distance in meters. */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Initial true bearing from point 1 to point 2, in degrees [0, 360). */
    fun initialBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return normalize(Math.toDegrees(atan2(y, x)))
    }

    fun normalize(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0
    fun normalize(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    /** Signed smallest difference a - b, in (-180, 180]. */
    fun angleDiff(a: Float, b: Float): Float {
        val d = normalize(a - b)
        return if (d > 180f) d - 360f else d
    }

    /** 8-point compass label for a heading. */
    fun cardinal(deg: Float): String = CARDINALS[(normalize(deg) / 45f).roundToInt() % 8]
}
