package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.CastMember
import com.appsmarttechnology.vmoxplay.data.EpisodeItem
import com.appsmarttechnology.vmoxplay.data.SeasonInfo
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import com.appsmarttechnology.vmoxplay.data.TitleDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.concurrent.TimeUnit

/**
 * Ficha de páginas HTML (anime LAT/TIO y cuevana3v): lee título, póster, sinopsis y
 * los episodios para reutilizar la misma pantalla de detalle que P1.
 */
object HtmlDetailLoader {

    data class Data(val details: TitleDetails, val episodes: List<EpisodeItem>)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun load(source: Source, pageUrl: String): Data? = withContext(Dispatchers.IO) {
        val html = fetch(pageUrl, source.domain)
        if (html.isBlank()) return@withContext null
        val document = Jsoup.parse(html, pageUrl)

        val title = firstNonBlank(
            document.selectFirst("meta[property=og:title]")?.attr("content"),
            document.selectFirst("h1")?.text(),
            document.title()
        ) ?: return@withContext null

        val poster = firstNonBlank(
            document.selectFirst("meta[property=og:image]")?.attr("content"),
            document.selectFirst(
                "img[src*=poster], img[src*=cover], img[src*=uploads], " +
                    "img[src*=tmdb], .anime__poster img, .poster img, article img"
            )?.absUrl("src")
        )

        val overview = firstNonBlank(
            document.selectFirst("meta[property=og:description]")?.attr("content"),
            document.selectFirst("meta[name=description]")?.attr("content"),
            document.selectFirst(".anime__sinopsis, .sinopsis, .description, #description, .wp-content p")
                ?.text()
        )

        val episodes = ArrayList<EpisodeItem>()
        val seasonCounts = LinkedHashMap<Int, Int>()

        // 1) Anime (LAT/TIO): episodios enlazados como /ver/…
        collectEpisodes(document, "a[href*='/ver/']", episodes)

        // 2) cuevana3v: la ficha lista temporadas (/temporada-N) y cada
        //    temporada lista sus episodios (/episodio-SxE).
        if (episodes.isEmpty() && source.domain.contains("cuevana3v")) {
            val seasonUrls = document.select("a[href*='/temporada-']")
                .map { it.absUrl("href").ifBlank { it.attr("href") } }
                .filter { it.isNotBlank() }
                .distinct()
                .take(8)
            for (seasonUrl in seasonUrls) {
                val seasonHtml = fetch(seasonUrl, source.domain)
                if (seasonHtml.isBlank()) continue
                val seasonDocument = Jsoup.parse(seasonHtml, seasonUrl)
                collectEpisodes(seasonDocument, "a[href*='/episodio-']", episodes)
            }
        }

        episodes.forEach { episode ->
            seasonCounts[episode.season] = (seasonCounts[episode.season] ?: 0) + 1
        }

        val isMoviePage = pageUrl.contains("/pelicula/")
        val details = TitleDetails(
            key = pageUrl,
            kind = if (episodes.isEmpty() && isMoviePage) "pelicula" else "serie",
            title = cleanTitle(title),
            overview = overview,
            year = Regex("\\((\\d{4})\\)").find(title)?.groupValues?.get(1)
                ?: Regex("(\\d{4})").find(document.title())?.groupValues?.get(1),
            runtimeMinutes = null,
            rating = null,
            posterUrl = poster,
            backdropUrl = null,
            genres = emptyList(),
            cast = emptyList<CastMember>(),
            seasons = if (episodes.isEmpty()) emptyList() else seasonCounts.entries
                .sortedBy { it.key }
                .map { (season, count) ->
                    SeasonInfo(
                        number = season,
                        name = "Temporada $season",
                        episodeCount = count,
                        posterUrl = poster
                    )
                },
            episodeItemId = null
        )
        Data(details, episodes.sortedWith(compareBy({ it.season }, { it.number })))
    }

    private fun collectEpisodes(document: Document, selector: String, out: MutableList<EpisodeItem>) {
        for (node in document.select(selector)) {
            val url = node.absUrl("href").ifBlank { node.attr("href") }
            if (url.isBlank() || out.any { it.playerUrl == url }) continue
            val raw = node.text().trim()
            val seasonNumber = Regex("episodio-(\\d+)x(\\d+)", RegexOption.IGNORE_CASE)
                .find(url)
            val season = seasonNumber?.groupValues?.get(1)?.toIntOrNull() ?: 1
            val number = seasonNumber?.groupValues?.get(2)?.toIntOrNull()
                ?: Regex("(\\d+)\\s*$").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                ?: (out.count { it.season == season } + 1)
            out += EpisodeItem(
                season = season,
                number = number,
                title = cleanEpisodeTitle(raw.ifBlank { "Episodio $number" }),
                overview = null,
                runtimeMinutes = null,
                stillUrl = null,
                playerUrl = url,
                playable = true,
                key = url
            )
        }
    }

    private fun fetch(url: String, domain: String): String = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SourceConfig.USER_AGENT)
            .header("Accept-Language", "es-ES,es;q=0.9")
            .header("Referer", "https://$domain/")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) "" else response.body?.string().orEmpty()
        }
    }.getOrDefault("")

    private fun cleanTitle(raw: String): String =
        raw.substringBefore(" — ").substringBefore(" - ")
            .replace(Regex("^Ver\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(Serie|Película|Pelicula)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+Gratis en HD.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+Online\\s+HD\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun cleanEpisodeTitle(raw: String): String {
        var label = raw.replace(Regex("\\s+"), " ").trim()
        val head = label.substringBefore(',').trim()
        if (head.length >= 6 && head.length % 2 == 0) {
            val half = head.substring(0, head.length / 2)
            if (half == head.substring(head.length / 2)) {
                label = label.removePrefix(half).trimStart(',', ' ')
            }
        }
        return label
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()
}
