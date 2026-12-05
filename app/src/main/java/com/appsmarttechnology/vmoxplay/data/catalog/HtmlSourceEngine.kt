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
            parse(source, html, url)
        }

    /** Extrae las fichas cuyo enlace contiene alguno de los [Source.detailPaths]. */
    fun parse(source: Source, html: String, baseUrl: String): List<SearchResult> {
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
                val title = firstNonBlank(
                    anchor.attr("title"),
                    image?.attr("alt"),
                    anchor.text()
                ) ?: continue

                val isSeries = path.contains("serie")
                results += SearchResult(
                    title = title,
                    pageUrl = pageUrl,
                    posterUrl = posterOf(image),
                    year = Regex("(19|20)\\d{2}").find(title)?.value,
                    kind = if (isSeries) "Serie" else "Película",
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
}
