package app.liquorcompass.data

import app.liquorcompass.util.Geo

data class Store(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val address: String? = null,
)

/** A circle around which stores were downloaded. Used to decide if the cache is trustworthy offline. */
data class CachedArea(val lat: Double, val lon: Double, val radiusM: Int, val fetchedAt: Long)

data class StoreCache(
    val stores: List<Store> = emptyList(),
    val areas: List<CachedArea> = emptyList(),
)

const val DEFAULT_STORE_NAME = "Liquor store"

fun StoreCache.nearestTo(lat: Double, lon: Double): Pair<Store, Double>? {
    var best: Store? = null
    var bestDist = Double.MAX_VALUE
    for (s in stores) {
        val d = Geo.distanceMeters(lat, lon, s.lat, s.lon)
        if (d < bestDist) {
            bestDist = d
            best = s
        }
    }
    return best?.let { it to bestDist }
}

/**
 * True when the downloaded areas prove there is no closer store than [nearestDistM]:
 * the circle around the user with that radius lies fully inside one downloaded area.
 * With no store at all, the user must be near the centre of a maximum-radius search.
 */
fun StoreCache.covers(
    lat: Double,
    lon: Double,
    nearestDistM: Double?,
    maxRadiusM: Int,
    now: Long = System.currentTimeMillis(),
    maxAgeMs: Long = Long.MAX_VALUE,
): Boolean = areas.any { area ->
    if (now - area.fetchedAt > maxAgeMs) return@any false
    val fromCenter = Geo.distanceMeters(area.lat, area.lon, lat, lon)
    if (nearestDistM == null) {
        area.radiusM >= maxRadiusM && fromCenter < 2_000
    } else {
        fromCenter + nearestDistM <= area.radiusM
    }
}
