package com.appsmarttechnology.vmoxplay.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Búsqueda "clásica": pide el HTML con OkHttp y lo interpreta con Jsoup.
 *
 * Muchos sitios devuelven una página vacía y pintan los resultados con JavaScript.
 * En ese caso devuelve una lista vacía y la app recurre a [DomSearchEngine].
 */
object HttpSearchEngine {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun search(query: String): List<SearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "${SourceConfig.BASE_URL}/?s=$encoded"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SourceConfig.USER_AGENT)
            .header("Accept-Language", "es-ES,es;q=0.9")
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val html = response.body?.string().orEmpty()
                if (html.isBlank()) return emptyList()
                parse(html, url)
            }
        }.getOrDefault(emptyList())
    }

    /** Extrae fichas de película/serie de un HTML ya descargado. Público para las pruebas. */
    fun parse(html: String, baseUrl: String): List<SearchResult> {
        val document: Document = Jsoup.parse(html, baseUrl)
        val anchors = document.select("a[href*='/pelicula/'], a[href*='/serie/']")
        val results = ArrayList<SearchResult>()
        val seen = HashSet<String>()

        for (anchor in anchors) {
            val pageUrl = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            if (pageUrl.isBlank() || !pageUrl.startsWith("http")) continue
            if (!seen.add(pageUrl)) continue

            val image = anchor.selectFirst("img")
            val title = firstNonBlank(
                anchor.attr("title"),
                image?.attr("alt"),
                anchor.text()
            ) ?: continue

            results += SearchResult(
                title = title,
                pageUrl = pageUrl,
                posterUrl = posterOf(image),
                year = yearOf(title),
                kind = if (pageUrl.contains("/serie/")) "Serie" else "Película"
            )

            if (results.size >= MAX_RESULTS) break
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

    private fun yearOf(title: String): String? {
        val match = Regex("""\((19|20)\d{2}\)""").find(title) ?: return null
        return match.value.replace("(", "").replace(")", "")
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()?.replace(Regex("\\s+"), " ")

    private const val MAX_RESULTS = 60
}
