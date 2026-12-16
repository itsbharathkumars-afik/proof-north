package app.liquorcompass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Looks up liquor stores (OpenStreetMap `shop=alcohol` / `shop=wine`) through the free
 * Overpass API. No API key needed. Only the search coordinates are sent.
 */
class OverpassClient(
    private val endpoints: List<String> = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    ),
) {
    suspend fun fetchStores(lat: Double, lon: Double, radiusM: Int): List<Store> = withContext(Dispatchers.IO) {
        // Locale.US so coordinates always use '.' as the decimal separator.
        val around = String.format(Locale.US, "around:%d,%.6f,%.6f", radiusM, lat, lon)
        val query = """[out:json][timeout:25];nwr["shop"~"^(alcohol|wine)$"]($around);out center tags;"""
        var lastError: Exception? = null
        for (endpoint in endpoints) {
            try {
                return@withContext parseOverpass(post(endpoint, query))
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("No Overpass endpoint configured")
    }

    private fun post(endpoint: String, query: String): String {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 40_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("User-Agent", "LiquorCompass/1.0 (Android)")
            conn.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray()) }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

/** Parses an Overpass `out center tags` JSON response. */
internal fun parseOverpass(body: String): List<Store> {
    val elements = JSONObject(body).optJSONArray("elements") ?: return emptyList()
    val out = ArrayList<Store>(elements.length())
    for (i in 0 until elements.length()) {
        val e = elements.optJSONObject(i) ?: continue
        val center = e.optJSONObject("center")
        val point = when {
            e.has("lat") && e.has("lon") -> e
            center != null -> center
            else -> continue
        }
        val tags = e.optJSONObject("tags")
        val name = tags?.optString("name").orEmpty()
            .ifBlank { tags?.optString("brand").orEmpty() }
            .ifBlank { DEFAULT_STORE_NAME }
        val house = tags?.optString("addr:housenumber").orEmpty()
        val street = tags?.optString("addr:street").orEmpty()
        val address = listOf(house, street).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }
        out += Store(
            id = "${e.optString("type")}/${e.optLong("id")}",
            name = name,
            lat = point.getDouble("lat"),
            lon = point.getDouble("lon"),
            address = address,
        )
    }
    return out
}
