package app.liquorcompass.data

import org.json.JSONArray
import org.json.JSONObject

/** JSON (de)serialisation for the on-device store cache. */
internal object StoreCacheCodec {
    fun encode(cache: StoreCache): String {
        val stores = JSONArray()
        cache.stores.forEach { s ->
            stores.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("lat", s.lat)
                put("lon", s.lon)
                s.address?.let { put("addr", it) }
            })
        }
        val areas = JSONArray()
        cache.areas.forEach { a ->
            areas.put(JSONObject().apply {
                put("lat", a.lat)
                put("lon", a.lon)
                put("r", a.radiusM)
                put("t", a.fetchedAt)
            })
        }
        return JSONObject().apply {
            put("version", 1)
            put("stores", stores)
            put("areas", areas)
        }.toString()
    }

    fun decode(text: String): StoreCache {
        val root = JSONObject(text)
        val stores = root.optJSONArray("stores")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Store(
                    id = o.getString("id"),
                    name = o.optString("name").ifBlank { DEFAULT_STORE_NAME },
                    lat = o.getDouble("lat"),
                    lon = o.getDouble("lon"),
                    address = o.optString("addr").ifBlank { null },
                )
            }
        }.orEmpty()
        val areas = root.optJSONArray("areas")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                CachedArea(o.getDouble("lat"), o.getDouble("lon"), o.getInt("r"), o.getLong("t"))
            }
        }.orEmpty()
        return StoreCache(stores, areas)
    }
}
