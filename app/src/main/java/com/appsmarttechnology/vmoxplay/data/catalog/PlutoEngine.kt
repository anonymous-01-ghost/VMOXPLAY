package com.appsmarttechnology.vmoxplay.data.catalog

import android.util.Log
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Pluto TV (servicio oficial): su buscador web es una SPA, pero su API GraphQL
 * responde directamente, así que la búsqueda no necesita WebView.
 */
object PlutoEngine {

    private const val TAG = "VMOXPluto"

    private val SEARCH_QUERY = """
        query Search(${'\$'}q: String) {
          searchVODContent(input: {query: ${'\$'}q}) {
            total
            data { contentType href id thumb title }
          }
        }
    """

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun search(source: Source, query: String): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("query", SEARCH_QUERY.trimIndent())
                put("variables", JSONObject().put("q", query))
            }.toString()

            val request = Request.Builder()
                .url("https://${source.domain}/api/tn/app-shell/graphql/")
                .header("User-Agent", SourceConfig.USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Origin", "https://${source.domain}")
                .header("Referer", "https://${source.domain}/latam")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            val body = runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) "" else response.body?.string().orEmpty()
                }
            }.getOrDefault("")

            Log.d(TAG, "respuesta ${body.length} bytes")
            if (body.isBlank()) return@withContext emptyList()

            val results = ArrayList<SearchResult>()
            runCatching {
                val data = JSONObject(body)
                    .getJSONObject("data")
                    .getJSONObject("searchVODContent")
                    .optJSONArray("data") ?: return@runCatching
                for (index in 0 until data.length()) {
                    val item = data.optJSONObject(index) ?: continue
                    val title = item.optString("title").trim()
                    val href = item.optString("href").trim()
                    if (title.isBlank() || href.isBlank()) continue
                    // La API devuelve también "relacionados": se queda solo lo buscado.
                    if (!matchesQuery(title, query)) continue

                    val path = if (href.startsWith("/latam")) href else "/latam$href"
                    val isSeries = item.optString("contentType") == "show"
                    results += SearchResult(
                        title = title,
                        pageUrl = "https://${source.domain}$path",
                        posterUrl = item.optString("thumb").ifBlank { null },
                        year = null,
                        kind = if (isSeries) "Serie" else "Película",
                        sourceId = source.id,
                        sourceLabel = source.label
                    )
                }
            }

            Log.d(TAG, "${source.label}: ${results.size} resultados para «$query»")
            results
        }

    /** Compara sin acentos ni signos: todas las palabras buscadas deben aparecer. */
    private fun matchesQuery(title: String, query: String): Boolean {
        fun normalize(text: String): String = java.text.Normalizer
            .normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val haystack = normalize(title)
        val words = normalize(query).split(' ').filter { it.length >= 2 }
        if (words.isEmpty()) return true
        return words.all { haystack.contains(it) }
    }
}
