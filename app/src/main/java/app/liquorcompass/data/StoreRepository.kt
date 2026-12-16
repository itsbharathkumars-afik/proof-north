package app.liquorcompass.data

import android.content.Context
import app.liquorcompass.util.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Stores downloaded while online are kept in a JSON file in app storage, so the
 * nearest store can still be found (with GPS only) when there is no network.
 */
class StoreRepository(
    context: Context,
    private val client: OverpassClient = OverpassClient(),
) {
    private val file = File(context.filesDir, "stores_cache.json")
    private val mutex = Mutex()

    private val _cache = MutableStateFlow(StoreCache())
    val cache: StateFlow<StoreCache> = _cache.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    suspend fun load() {
        val data = withContext(Dispatchers.IO) {
            runCatching { if (file.exists()) StoreCacheCodec.decode(file.readText()) else null }.getOrNull()
        }
        if (data != null) _cache.value = data
        _loaded.value = true
    }

    /** True if the saved data is recent enough and covers this spot, so no download is needed. */
    fun isUpToDateFor(lat: Double, lon: Double): Boolean {
        val c = _cache.value
        return c.covers(lat, lon, c.nearestTo(lat, lon)?.second, MAX_RADIUS_M, maxAgeMs = MAX_AGE_MS)
    }

    /** Downloads stores around a point, widening the search until something is found. */
    suspend fun refreshAround(lat: Double, lon: Double): Int {
        for (radius in SEARCH_RADII_M) {
            val stores = client.fetchStores(lat, lon, radius)
            merge(stores, CachedArea(lat, lon, radius, System.currentTimeMillis()))
            if (stores.isNotEmpty()) return stores.size
        }
        return 0
    }

    private suspend fun merge(fresh: List<Store>, area: CachedArea) = mutex.withLock {
        val current = _cache.value
        val freshIds = fresh.mapTo(HashSet()) { it.id }
        val byId = LinkedHashMap<String, Store>()
        current.stores.forEach { s ->
            // Drop stores inside the searched circle that OSM no longer lists (closed shops).
            val inside = Geo.distanceMeters(area.lat, area.lon, s.lat, s.lon) < area.radiusM - 100
            if (!inside || s.id in freshIds) byId[s.id] = s
        }
        fresh.forEach { byId[it.id] = it }
        val updated = StoreCache(byId.values.toList(), (current.areas + area).takeLast(MAX_AREAS))
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(StoreCacheCodec.encode(updated))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
        _cache.value = updated
    }

    companion object {
        val SEARCH_RADII_M = listOf(10_000, 30_000, 80_000)
        val MAX_RADIUS_M = SEARCH_RADII_M.last()
        const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
        private const val MAX_AREAS = 30
    }
}
