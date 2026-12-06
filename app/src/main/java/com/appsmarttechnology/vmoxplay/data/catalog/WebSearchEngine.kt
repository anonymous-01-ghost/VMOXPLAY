package com.appsmarttechnology.vmoxplay.data.catalog

import android.util.Log
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Búsqueda web automática para las páginas cuyo buscador propio está roto.
 *
 * Se consulta DuckDuckGo limitando el resultado a cada dominio (`site:dominio`) y
 * se devuelven las fichas encontradas, ya etiquetadas con la fuente (v1…v9).
 */
object WebSearchEngine {

    private const val TAG = "VMOXWebSearch"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** Busca [query] en los dominios indicados y devuelve fichas únicas. */
    suspend fun search(query: String, sources: List<Source>): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, SearchResult>()
            if (sources.isEmpty()) return@withContext emptyList()
            // Una sola consulta (menos bloqueo). Se piden resultados "ver online" y se
            // conservan solo los de nuestras páginas.
            val term = "\"$query\" ver online doblaje español"
            val html = fetch(term)
            Log.d(TAG, "ddg: ${html.length} bytes")
            if (html.isNotBlank()) parse(html, sources, found)
            if (found.isEmpty() && html.isBlank()) {
                delay(400)
                val retry = fetch("\"$query\" pelicula completa")
                if (retry.isNotBlank()) parse(retry, sources, found)
            }
            Log.d(TAG, "${found.size} fichas web para «$query»")
            found.values.toList()
        }

    private fun fetch(term: String): String {
        val encoded = URLEncoder.encode(term, "UTF-8")
        val urls = listOf(
            "https://html.duckduckgo.com/html/?q=$encoded",
            "https://www.bing.com/search?q=$encoded&setlang=es"
        )
        for (url in urls) {
            val html = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", SourceConfig.USER_AGENT)
                    .header("Accept-Language", "es-ES,es;q=0.9")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) "" else response.body?.string().orEmpty()
                }
            }.getOrDefault("")
            Log.d(TAG, "fetch ${url.substringBefore("?")} -> ${html.length} bytes")
            if (html.length > 2000) return html
        }
        return ""
    }

    private fun parse(html: String, sources: List<Source>, out: MutableMap<String, SearchResult>) {
        val document = Jsoup.parse(html)
        for (anchor in document.select("a.result__a, li.b_algo h2 a")) {
            val pageUrl = resolve(anchor.attr("href"))
            if (pageUrl.isBlank() || !pageUrl.contains("/detail/")) continue
            val host = runCatching { java.net.URI(pageUrl).host.lowercase() }.getOrNull() ?: continue
            val source = sources.firstOrNull { host == it.domain.removePrefix("www.").lowercase() ||
                host.endsWith("." + it.domain.removePrefix("www.").lowercase()) } ?: continue
            if (out.containsKey(pageUrl)) continue

            val title = cleanTitle(anchor.text().trim())
            if (title.isBlank()) continue

            val isSeries = pageUrl.contains("/drama/") || pageUrl.contains("/serie/")
            out[pageUrl] = SearchResult(
                title = title,
                pageUrl = pageUrl,
                posterUrl = null,
                year = Regex("(19|20)\\d{2}").find(title)?.value,
                kind = if (isSeries) "Serie" else "Película",
                sourceId = source.id,
                sourceLabel = source.label
            )
        }
    }

    /** DuckDuckGo envuelve los enlaces en /l/?uddg=…; se extrae la URL real. */
    private fun resolve(href: String): String {
        val url = when {
            href.startsWith("//") -> "https:$href"
            href.startsWith("/") -> "https://duckduckgo.com$href"
            else -> href
        }
        val marker = "uddg="
        val index = url.indexOf(marker)
        if (index < 0) return url
        val encoded = url.substring(index + marker.length).substringBefore('&')
        return runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(url)
    }

    private fun cleanTitle(raw: String): String =
        raw.replace(Regex("^\\[[^\\]]*\\]\\s*"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
