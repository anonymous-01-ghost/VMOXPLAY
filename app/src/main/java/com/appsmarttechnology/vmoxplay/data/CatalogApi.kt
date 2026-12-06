package com.appsmarttechnology.vmoxplay.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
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

    /** Géneros disponibles para un tipo (slug a nombre), para los chips de las galerías. */
    fun genres(kind: String): List<Pair<String, String>> {
        val body = getJson("$API_BASE/listing?kind=$kind&page=1") ?: return emptyList()
        val filters = body.optJSONObject("catalog_filters") ?: return emptyList()
        val array = filters.optJSONArray("genres") ?: return emptyList()
        val out = ArrayList<Pair<String, String>>()
        for (index in 0 until array.length()) {
            val genre = array.optJSONObject(index) ?: continue
            val slug = genre.optString("slug")
            if (slug.isBlank()) continue
            out += slug to genre.optString("title").ifBlank { slug }
        }
        return out
    }

    /** Página del catálogo por tipo: `movie` o `serie`. Devuelve también la página siguiente. */
    fun list(kind: String, page: Int, order: String = "views_total"): CatalogPage {
        val body = getJson("$API_BASE/listing?kind=$kind&order=$order&page=$page")
            ?: return CatalogPage(emptyList(), null)
        val items = body.optJSONArray("items") ?: return CatalogPage(emptyList(), null)
        val pagination = body.optJSONObject("pagination")
        val hasNext = pagination?.optBoolean("has_next", false) ?: false
        val totalPages = pagination?.optInt("total_pages", 0) ?: 0
        return CatalogPage(
            items = parseItems(items),
            nextPage = if (hasNext) page + 1 else null,
            totalPages = totalPages
        )
    }

    /** Catálogo filtrado por género usando la taxonomía real de P1. */
    fun byGenre(genreSlug: String, page: Int): CatalogPage {
        val body = getJson("$API_BASE/taxonomies/genre/$genreSlug?page=$page")
            ?: return CatalogPage(emptyList(), null)
        val items = body.optJSONArray("items") ?: return CatalogPage(emptyList(), null)
        val pagination = body.optJSONObject("pagination")
        val hasNext = pagination?.optBoolean("has_next", false) ?: false
        val totalPages = pagination?.optInt("total_pages", 0) ?: 0
        return CatalogPage(
            items = parseItems(items),
            nextPage = if (hasNext) page + 1 else null,
            totalPages = totalPages
        )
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
            val rawKind = item.optString("kind")
        val kind = when (rawKind) {
            "movie" -> "Película"
            "anime" -> "Anime"
            else -> "Serie"
        }
            val year = item.optInt("year", 0).takeIf { it > 0 }?.toString()
            val poster = imageUrl(item.optString("poster_path"), "w342")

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

    // ---------------------------------------------------------------- Fichas

    /** Ficha completa (película o serie) con reparto, géneros y temporadas. */
    fun details(pageUrl: String): TitleDetails? {
        val kind = when {
            pageUrl.contains("/serie/") -> "serie"
            pageUrl.contains("/anime/") -> "anime"
            pageUrl.contains("/pelicula/") -> "movie"
            else -> return null
        }
        val slug = pageUrl.trimEnd('/').substringAfterLast('/')
        if (slug.isBlank()) return null

        val body = getJson("$API_BASE/content/$kind/$slug") ?: return null
        val item = body.optJSONObject("item") ?: return null
        val title = item.optString("title")
        if (title.isBlank()) return null

        val genres = ArrayList<String>()
        item.optJSONArray("genres")?.let { array ->
            for (index in 0 until array.length()) {
                val genre = array.optJSONObject(index) ?: continue
                val name = genre.optString("title").ifBlank { genre.optString("name") }
                if (name.isNotBlank()) genres += name
            }
        }

        val cast = ArrayList<CastMember>()
        body.optJSONArray("cast")?.let { array ->
            for (index in 0 until array.length()) {
                val member = array.optJSONObject(index) ?: continue
                val name = member.optString("name")
                if (name.isBlank()) continue
                cast += CastMember(
                    name = name,
                    role = member.optString("role").ifBlank { null },
                    photoUrl = member.optString("profile_url").ifBlank { null }
                )
            }
        }

        val seasons = ArrayList<SeasonInfo>()
        body.optJSONArray("episode_seasons")?.let { array ->
            for (index in 0 until array.length()) {
                val season = array.optJSONObject(index) ?: continue
                val number = season.optInt("season", 0)
                if (number <= 0) continue
                seasons += SeasonInfo(
                    number = number,
                    name = season.optString("name").ifBlank { "Temporada $number" },
                    episodeCount = season.optInt("count", 0),
                    posterUrl = imageUrl(season.optString("poster_path"), "w185")
                )
            }
        }

        // El id de episodios viene dentro de las URLs del "episode_loader"
        // (item_id=123), no como campo suelto.
        val loader = body.optJSONObject("episode_loader")
        val episodeItemId = loader?.let { data ->
            val fromUrl = Regex("""item_id=(\d+)""")
                .find(data.optString("episodes_url"))
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
            fromUrl ?: data.optInt("item_id", 0).takeIf { it > 0 }
        } ?: item.optInt("catalog_item_id", 0).takeIf { it > 0 }

        return TitleDetails(
            key = pageUrl,
            kind = if (kind == "anime") "serie" else kind,
            title = title,
            overview = item.optString("overview").ifBlank { null },
            year = item.optInt("year", 0).takeIf { it > 0 }?.toString(),
            runtimeMinutes = item.optInt("runtime", 0).takeIf { it > 0 },
            rating = item.optDouble("vote_average", 0.0).takeIf { it > 0 }
                ?.let { String.format(Locale.US, "%.1f", it) },
            posterUrl = imageUrl(item.optString("poster_path"), "w342"),
            backdropUrl = imageUrl(item.optString("backdrop_path"), "w780"),
            genres = genres,
            cast = cast,
            seasons = seasons,
            episodeItemId = episodeItemId
        )
    }

    /** Episodios de una temporada, con su enlace de reproductor. */
    fun episodes(itemId: Int, season: Int): List<EpisodeItem> {
        val url = "$API_BASE/episodes?item_id=$itemId&season=$season&limit=50&page=1"
        val body = getJson(url) ?: return emptyList()
        val array = body.optJSONArray("episodes") ?: return emptyList()

        val episodes = ArrayList<EpisodeItem>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val number = item.optInt("episode", 0)
            if (number <= 0) continue
            val playerUrl = item.optString("player_url").ifBlank { null }
            episodes += EpisodeItem(
                season = item.optInt("season", season),
                number = number,
                title = item.optString("title").ifBlank { "Episodio $number" },
                overview = item.optString("overview").ifBlank { null },
                runtimeMinutes = item.optInt("runtime", 0).takeIf { it > 0 },
                stillUrl = imageUrl(item.optString("still_path"), "w300"),
                playerUrl = playerUrl,
                playable = item.optBoolean("playable", false) || playerUrl != null,
                key = item.optString("url").ifBlank { "s$season-e$number" }
            )
        }
        return episodes.sortedBy { it.number }
    }

    /** Construye una URL absoluta de imagen de TMDB a partir de su ruta. */
    fun imageUrl(path: String?, size: String): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http")) return path
        return "https://image.tmdb.org/t/p/$size$path"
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
