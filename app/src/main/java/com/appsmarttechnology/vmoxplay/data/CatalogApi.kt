package com.appsmarttechnology.vmoxplay.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * API REST pública del sitio (`/api/rest/v1/...`).
 *
 * - `search` devuelve las fichas ya normalizadas en JSON, sin depender del render del sitio.
 * - `playbackUrl` resuelve la página del reproductor incrustado de una ficha.
 */
object CatalogApi {

    private const val API_BASE = SourceConfig.BASE_URL + "/api/rest/v1"
    private const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val playerCache = ConcurrentHashMap<String, String>()

    fun search(query: String): List<SearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = getJson("$API_BASE/search?q=$encoded") ?: return emptyList()
        val items = body.optJSONArray("items") ?: return emptyList()
        return parseItems(items)
    }

    /** Devuelve la URL del reproductor incrustado (o null si la ficha no la expone). */
    fun playbackUrl(pageUrl: String): String? {
        if (pageUrl.contains("/e/movie/") || pageUrl.contains("/e/serie/")) return pageUrl
        playerCache[pageUrl]?.let { return it }

        val kind = when {
            pageUrl.contains("/pelicula/") -> "movie"
            pageUrl.contains("/serie/") -> "serie"
            else -> return null
        }
        val slug = pageUrl.trimEnd('/').substringAfterLast('/')
        if (slug.isBlank()) return null

        val body = getJson("$API_BASE/content/$kind/$slug") ?: return null
        val playerUrl = body.optJSONObject("item")?.optString("player_url").orEmpty()
        if (playerUrl.isBlank()) return null

        playerCache[pageUrl] = playerUrl
        return playerUrl
    }

    private fun parseItems(items: JSONArray): List<SearchResult> {
        val results = ArrayList<SearchResult>()
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            val title = item.optString("title")
            if (title.isBlank()) continue

            val relative = item.optString("url")
            if (relative.isBlank()) continue

            val pageUrl = if (relative.startsWith("http")) relative else SourceConfig.BASE_URL + relative
            val kind = if (item.optString("kind") == "movie") "Película" else "Serie"
            val year = item.optInt("year", 0).takeIf { it > 0 }?.toString()

            val posterPath = item.optString("poster_path")
            val poster = when {
                posterPath.isBlank() -> null
                posterPath.startsWith("http") -> posterPath
                else -> POSTER_BASE + posterPath
            }

            results += SearchResult(
                title = title,
                pageUrl = pageUrl,
                posterUrl = poster,
                year = year,
                kind = kind
            )
        }
        return results
    }

    private fun getJson(url: String): JSONObject? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SourceConfig.USER_AGENT)
            .header("Accept", "application/json")
            .header("Referer", SourceConfig.BASE_URL + "/")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val raw = response.body?.string() ?: return null
            JSONObject(raw)
        }
    }.getOrNull()
}
