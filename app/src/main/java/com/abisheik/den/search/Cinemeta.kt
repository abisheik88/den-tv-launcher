package com.abisheik.den.search

import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One title from Cinemeta (the public Stremio catalogue Nuvio uses). [id] is an IMDb id ("tt…"). */
data class CatalogItem(val id: String, val type: String, val name: String, val poster: String?, val year: String?)

/** Parses a Cinemeta catalog response (`{"metas":[{id,type,name,poster,releaseInfo},…]}`). Pure. */
object CinemetaParser {
    fun parse(json: String, limit: Int = 20): List<CatalogItem> = try {
        val metas = JSONObject(json).optJSONArray("metas") ?: return emptyList()
        val out = ArrayList<CatalogItem>()
        for (i in 0 until metas.length()) {
            if (out.size >= limit) break
            val m = metas.optJSONObject(i) ?: continue
            val id = m.optString("id")
            val type = m.optString("type")
            val name = m.optString("name").trim()
            if (!id.startsWith("tt") || name.isEmpty() || (type != "movie" && type != "series")) continue
            out += CatalogItem(
                id, type, name,
                m.optString("poster").takeIf { it.startsWith("http") },
                m.optString("releaseInfo").takeIf { it.isNotBlank() },
            )
        }
        out
    } catch (e: JSONException) {
        emptyList()
    }

    /** Movies and series merged: alternate so neither kind buries the other, no duplicates. */
    fun merge(movies: List<CatalogItem>, series: List<CatalogItem>, limit: Int = 20): List<CatalogItem> {
        val out = LinkedHashMap<String, CatalogItem>()
        val n = maxOf(movies.size, series.size)
        for (i in 0 until n) {
            movies.getOrNull(i)?.let { out.putIfAbsent(it.id, it) }
            series.getOrNull(i)?.let { out.putIfAbsent(it.id, it) }
        }
        return out.values.take(limit)
    }

    /** The catalog search URL for [type] ("movie" or "series"). Only the typed words leave the TV. */
    fun url(type: String, query: String): String =
        "https://v3-cinemeta.strem.io/catalog/$type/top/search=" +
            URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20") + ".json"
}

/** Fetches Cinemeta search results. Network on the caller's IO dispatcher; null-safe, never throws. */
object CinemetaClient {
    private const val TIMEOUT_MS = 8_000
    private const val MAX_BYTES = 512 * 1024

    fun search(type: String, query: String): List<CatalogItem> = runCatching {
        val conn = URL(CinemetaParser.url(type, query)).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != 200) return@runCatching emptyList()
            val body = conn.inputStream.use { input ->
                val bytes = input.readNBytesCompat(MAX_BYTES)
                String(bytes, Charsets.UTF_8)
            }
            CinemetaParser.parse(body)
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
