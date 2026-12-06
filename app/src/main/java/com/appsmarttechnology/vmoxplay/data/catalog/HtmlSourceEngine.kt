package com.appsmarttechnology.vmoxplay.data.catalog

import android.util.Log
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Búsqueda en páginas HTML clásicas: se pide el buscador con OkHttp y se leen las
 * fichas con Jsoup. Es mucho más rápida que usar el WebView.
 */
object HtmlSourceEngine {

    private const val TAG = "VMOXHtml"
    private const val MAX_RESULTS = 40

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun search(source: Source, query: String): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://${source.domain}${source.searchPath}$encoded"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", SourceConfig.USER_AGENT)
                .header("Accept-Language", "es-ES,es;q=0.9")
                .header("Referer", "https://${source.domain}/")
                .build()

            val html = runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use ""
                    response.body?.string().orEmpty()
                }
            }.getOrDefault("")

            Log.d(TAG, "${source.label}: ${html.length} bytes desde $url")
            if (html.isBlank()) return@withContext emptyList()
            val matched = parse(source, html, url, query)
            Log.d(TAG, "${source.label}: ${matched.size} coinciden con «$query»")
            matched
        }

    /** Extrae las fichas cuyo enlace contiene alguno de los [Source.detailPaths]. */
    fun parse(
        source: Source,
        html: String,
        baseUrl: String,
        query: String? = null
    ): List<SearchResult> {
        val document = Jsoup.parse(html, baseUrl)
        val results = ArrayList<SearchResult>()
        val seen = HashSet<String>()

        for (path in source.detailPaths) {
            val anchors = document.select("a[href*='$path']")
            for (anchor in anchors) {
                val pageUrl = anchor.absUrl("href").ifBlank { anchor.attr("href") }
                if (pageUrl.isBlank() || !pageUrl.startsWith("http")) continue
                // Descartar el enlace del menú ("/peliculas/" sin slug).
                val pathPart = runCatching { java.net.URI(pageUrl).path.orEmpty() }.getOrDefault("")
                if (pathPart.trimEnd('/') == path.trimEnd('/')) continue
                if (!seen.add(pageUrl)) continue

                val image = anchor.selectFirst("img")
                val rawTitle = firstNonBlank(
                    anchor.attr("title"),
                    image?.attr("alt"),
                    anchor.text()
                ) ?: continue
                // Algunos sitios anteponen "película", "serie" o "ver" al título.
                val title = rawTitle
                    .replace(Regex("^(?:pel[ií]culas?|series?|ver)\\s+", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { rawTitle }

                // Se filtra mientras se recorre: así el límite no se llena con
                // "recomendados" que aparecen antes que los resultados reales.
                if (query != null && !matchesQuery(title, query)) continue

                val isAnime = path.contains("/anime/") ||source.id == "tio"
                val isSeries = isAnime || path.contains("serie")
                results += SearchResult(
                    title = title,
                    pageUrl = pageUrl,
                    posterUrl = posterOf(image),
                    year = Regex("(19|20)\\d{2}").find(title)?.value,
                    kind = when {
                        isAnime -> "Anime"
                        isSeries -> "Serie"
                        else -> "Película"
                    },
                    sourceId = source.id,
                    sourceLabel = source.label
                )
                if (results.size >= MAX_RESULTS) return results
            }
        }
        return results
    }

    private fun posterOf(image: Element?): String? {
        if (image == null) return null
        val candidates = listOf("data-src", "data-lazy-src", "data-original", "src")
        for (attribute in candidates) {
            val value = image.absUrl(attribute).ifBlank { image.attr(attribute) }
            if (value.isNotBlank() && value.startsWith("http")) return value
        }
        return null
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()?.replace(Regex("\\s+"), " ")

    // ------------------------------------------------------------- Reproducción

    /** Un enlace de reproducción encontrado en la ficha. */
    data class PlaybackCandidate(val url: String, val direct: Boolean)

    /**
     * Busca en la ficha los enlaces del reproductor.
     *
     * - icuevana3 usa una página `/ver.html` con `<source src="…mp4">` (directo).
     * - cuevana3v expone los embeds en `data-server` (algunos en base64 con `?v=`).
     */
    suspend fun playbackCandidates(source: Source, pageUrl: String): List<PlaybackCandidate> =
        withContext(Dispatchers.IO) {
            val candidates = LinkedHashSet<PlaybackCandidate>()
            val playerPage = when {
                source.domain.contains("icuevana3") -> pageUrl.trimEnd('/') + "/ver.html"
                source.domain.contains("pelisplusto") -> pageUrl.trimEnd('/') + "/play/"
                else -> pageUrl
            }

            val html = fetchHtml(playerPage, source)
            if (html.isBlank()) return@withContext emptyList()

            // 1) Etiquetas <source src="..."> (icuevana3: MP4 directo).
            Regex("<source[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .findAll(html)
                .forEach { match ->
                    val url = match.groupValues[1]
                    if (isMedia(url)) candidates += PlaybackCandidate(url, true)
                }

            // 2) Configuración de video.js: player.src({ src: '…' }).
            Regex("src\\s*:\\s*[\"']([^\"']+\\.(?:mp4|m3u8)[^\"']*)[\"']", RegexOption.IGNORE_CASE)
                .findAll(html)
                .forEach { match ->
                    candidates += PlaybackCandidate(match.groupValues[1], true)
                }

            // 2b) Cualquier URL directa de vídeo incrustada en la página.
            Regex("https?://[^\"'\\s<>]+\\.(?:mp4|m3u8)[^\"'\\s<>]*")
                .findAll(html)
                .forEach { match ->
                    val url = match.value.replace("&amp;", "&")
                    candidates += PlaybackCandidate(url, true)
                }

            // 3) Servidores/embeds de cuevana3v.
            Regex("data-server=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .findAll(html)
                .forEach { match ->
                    var url = match.groupValues[1]
                    if (url.isBlank()) return@forEach
                    val encoded = Regex("[?&]v=([A-Za-z0-9+/=_%-]+)").find(url)
                        ?.groupValues?.get(1)
                    if (encoded != null) {
                        runCatching {
                            val json = String(
                                android.util.Base64.decode(
                                    java.net.URLDecoder.decode(encoded, "UTF-8"),
                                    android.util.Base64.DEFAULT
                                )
                            )
                            if (json.startsWith("http")) url = json
                        }
                    }
                    candidates += PlaybackCandidate(url, isMedia(url))
                }

            val list = candidates.toList()
            Log.d(TAG, "${source.label}: ${list.size} enlaces de reproducción")
            list
        }

    private fun isMedia(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".mpd")
    }

    private fun fetchHtml(url: String, source: Source): String = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SourceConfig.USER_AGENT)
            .header("Accept-Language", "es-ES,es;q=0.9")
            .header("Referer", "https://${source.domain}/")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) "" else response.body?.string().orEmpty()
        }
    }.getOrDefault("")

    /** Compara sin acentos ni signos: todas las palabras buscadas deben aparecer. */
    private fun matchesQuery(title: String, query: String): Boolean {
        val haystack = normalize(title)
        val words = normalize(query).split(' ').filter { it.length >= 2 }
        if (words.isEmpty()) return true
        return words.all { haystack.contains(it) }
    }

    private fun normalize(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
