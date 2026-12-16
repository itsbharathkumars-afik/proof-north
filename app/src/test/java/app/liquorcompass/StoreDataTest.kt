package app.liquorcompass

import app.liquorcompass.data.CachedArea
import app.liquorcompass.data.DEFAULT_STORE_NAME
import app.liquorcompass.data.Store
import app.liquorcompass.data.StoreCache
import app.liquorcompass.data.StoreCacheCodec
import app.liquorcompass.data.covers
import app.liquorcompass.data.nearestTo
import app.liquorcompass.data.parseOverpass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreDataTest {
    private val overpassJson = """
        {"elements":[
          {"type":"node","id":1,"lat":12.97,"lon":77.59,
           "tags":{"shop":"alcohol","name":"MSIL","addr:housenumber":"12","addr:street":"MG Road"}},
          {"type":"way","id":2,"center":{"lat":12.98,"lon":77.60},"tags":{"shop":"wine","brand":"Tonique"}},
          {"type":"node","id":3,"lat":12.99,"lon":77.61,"tags":{"shop":"alcohol"}},
          {"type":"relation","id":4,"tags":{"shop":"alcohol"}}
        ]}
    """.trimIndent()

    @Test fun parsesNodesWaysAndFallbackNames() {
        val stores = parseOverpass(overpassJson)
        assertEquals(3, stores.size)
        assertEquals(Store("node/1", "MSIL", 12.97, 77.59, "12 MG Road"), stores[0])
        assertEquals("way/2", stores[1].id)
        assertEquals("Tonique", stores[1].name)
        assertEquals(12.98, stores[1].lat, 0.0)
        assertEquals(DEFAULT_STORE_NAME, stores[2].name)
        assertNull(stores[2].address)
    }

    @Test fun cacheRoundTrips() {
        val cache = StoreCache(
            parseOverpass(overpassJson),
            listOf(CachedArea(12.97, 77.59, 10_000, 1_700_000_000_000)),
        )
        assertEquals(cache, StoreCacheCodec.decode(StoreCacheCodec.encode(cache)))
    }

    @Test fun nearestPicksClosest() {
        val cache = StoreCache(parseOverpass(overpassJson))
        val (store, dist) = cache.nearestTo(12.981, 77.601)!!
        assertEquals("way/2", store.id)
        assertTrue(dist < 200)
        assertNull(StoreCache().nearestTo(0.0, 0.0))
    }

    @Test fun coverageNeedsNearestCircleInsideDownloadedArea() {
        val now = 1_000_000L
        val cache = StoreCache(areas = listOf(CachedArea(0.0, 0.0, 10_000, now)))
        // ~1.1 km from centre, store 2 km away: 3.1 km circle fits in 10 km.
        assertTrue(cache.covers(0.0, 0.01, 2_000.0, 80_000, now))
        // Store 9.5 km away from someone 1.1 km off-centre: a closer one could be outside.
        assertFalse(cache.covers(0.0, 0.01, 9_500.0, 80_000, now))
        // Stale data doesn't count when an age limit is given.
        assertFalse(cache.covers(0.0, 0.01, 2_000.0, 80_000, now + 10, maxAgeMs = 5))
        // No store at all: only proven empty after a max-radius search near here.
        assertFalse(cache.covers(0.0, 0.0, null, 80_000, now))
        val wide = StoreCache(areas = listOf(CachedArea(0.0, 0.0, 80_000, now)))
        assertTrue(wide.covers(0.0, 0.01, null, 80_000, now))
    }
}
