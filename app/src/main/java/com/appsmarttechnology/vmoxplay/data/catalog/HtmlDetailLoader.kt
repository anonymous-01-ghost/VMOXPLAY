package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.CastMember
import com.appsmarttechnology.vmoxplay.data.EpisodeItem
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import com.appsmarttechnology.vmoxplay.data.TitleDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.concurrent.TimeUnit

/**
 * Ficha de páginas HTML (anime): lee título, póster, sinopsis y los episodios
 * (`/ver/...`) para reutilizar la misma pantalla de detalle que P1.
 */
object HtmlDetailLoader {

    data class Data(val details: TitleDetails, val episodes: List<EpisodeItem>)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun load(source: Source, pageUrl: String): Data? = withContext(Dispatchers.IO) {
        val html = runCatching {
            val request = Request.Builder()
                .url(pageUrl)
                .header("User-Agent", SourceConfig.USER_AGENT)
                .header("Accept-Language", "es-ES,es;q=0.9")
                .header("Referer", "https://${source.domain}/")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) "" else response.body?.string().orEmpty()
            }
        }.getOrDefault("")

        if (html.isBlank()) return@withContext null
        val document = Jsoup.parse(html, pageUrl)

        val title = firstNonBlank(
            document.selectFirst("meta[property=og:title]")?.attr("content"),
            document.selectFirst("h1")?.text(),
            document.title()
        ) ?: return@withContext null

        val poster = firstNonBlank(
            document.selectFirst("meta[property=og:image]")?.attr("content"),
            document.selectFirst("img[src*=poster], img[src*=cover], img[src*=uploads], .anime__poster img, .poster img, article img")
                ?.absUrl("src")
        )

        val overview = firstNonBlank(
            document.selectFirst("meta[property=og:description]")?.attr("content"),
            document.selectFirst(".anime__sinopsis, .sinopsis, .description, #description")?.text()
        )

        val episodes = ArrayList<EpisodeItem>()
        val seen = HashSet<String>()
        val nodes = document.select("a[href*='/ver/']")
        for (node in nodes) {
            val url = node.absUrl("href").ifBlank { node.attr("href") }
            if (url.isBlank() || !seen.add(url)) continue
            val raw = node.text().trim()
            val number = Regex("(\\d+)\\s*$").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                ?: (episodes.size + 1)
            val label = raw.ifBlank { "Episodio $number" }
            episodes += EpisodeItem(
                season = 1,
                number = number,
                title = cleanEpisodeTitle(label),
                overview = null,
                runtimeMinutes = null,
                stillUrl = null,
                playerUrl = url,
                playable = true,
                key = url
            )
        }

        val details = TitleDetails(
            key = pageUrl,
            kind = "serie",
            title = cleanTitle(title),
            overview = overview,
            year = null,
            runtimeMinutes = null,
            rating = null,
            posterUrl = poster,
            backdropUrl = null,
            genres = emptyList(),
            cast = emptyList<CastMember>(),
            seasons = if (episodes.isEmpty()) emptyList() else listOf(
                com.appsmarttechnology.vmoxplay.data.SeasonInfo(
                    number = 1,
                    name = "Temporada 1",
                    episodeCount = episodes.size,
                    posterUrl = poster
                )
            ),
            episodeItemId = null
        )
        Data(details, episodes)
    }

    private fun cleanTitle(raw: String): String =
        raw.substringBefore(" — ").substringBefore(" - ")
            .replace(Regex("^Ver\\s+", RegexOption.IGNORE_CASE), "")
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
