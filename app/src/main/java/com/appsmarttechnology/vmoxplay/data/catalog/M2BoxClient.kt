package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * M2Box (m2box.app / movieboxhd.net): catálogo tipo MovieBox con API pública.
 *
 * La API exige un token de invitado JWT. Se obtiene enviando la cabecera
 * `X-Client-Token = "<unix_segundos>,<md5(unix_segundos_al_revés)>"`; el servidor
 * devuelve el JWT en la cabecera `x-user`. Con ese Bearer se consulta la ficha y
 * la reproducción, que entrega MP4 firmados (360p–1080p) sin DRM.
 */
object M2BoxClient {

    private const val HOST = "https://m2box.app"

    /** Ficha usada solo para obtener el token de invitado. */
    private const val BOOTSTRAP_PATH = "skip-and-loafer-qlyrToMa"

    /** UA de escritorio: el play de la API solo entrega streams si las cabeceras
     *  parecen de un navegador real (sec-ch-ua, Sec-Fetch-*…). */
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private var token: String? = null
    private var tokenTime: Long = 0L

    data class M2Detail(
        val title: String,
        val posterUrl: String?,
        val year: String?,
        val overview: String?,
        val kind: String,
        val subjectId: String,
        val seasons: List<Pair<Int, Int>>
    )

    // ------------------------------------------------------------------ búsqueda

    /** Busca en M2Box usando su API de búsqueda (con token de invitado). */
    suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("keyword", query)
            .put("page", 1)
            .put("perPage", 24)
            .put("subjectType", 0)
            .toString()
        val json = apiPost("$HOST/wefeed-h5api-bff/subject/search", body)
        val items = json?.optJSONObject("data")?.optJSONArray("items")
        if (items == null) {
            android.util.Log.d("VMOXM2", "search API sin items; se usa HTML")
            return@withContext searchFromHtml(query)
        }
        android.util.Log.d("VMOXM2", "search API items=${items.length()}")
        val out = ArrayList<SearchResult>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            buildResult(
                title = item.optString("title"),
                slug = item.optString("detailPath"),
                cover = item.optJSONObject("cover")?.optString("url"),
                genre = item.optString("genre"),
                type = item.optInt("subjectType", 0),
                year = Regex("(\\d{4})").find(item.optString("releaseDate"))?.groupValues?.get(1)
            )?.let { out += it }
        }
        out
    }

    /** Respaldo por HTML (por si la API de búsqueda falla). */
    private suspend fun searchFromHtml(query: String): List<SearchResult> {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val html = getText("$HOST/search?q=$encoded") ?: return emptyList()
        val paths = Regex("href=\"(/detail/[^\"]+)\"")
            .findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .take(12)
            .toList()
        val out = ArrayList<SearchResult>()
        for (rel in paths) {
            val detail = detail(rel.removePrefix("/detail/")) ?: continue
            out += SearchResult(
                title = detail.title,
                pageUrl = "$HOST$rel",
                posterUrl = detail.posterUrl,
                year = detail.year,
                kind = detail.kind,
                sourceId = "m2",
                sourceLabel = "M2"
            )
        }
        return out
    }

    // ------------------------------------------------------------------ categorías

    /**
     * Galería de una categoría del sitio (`k-drama`, `movies`, `tv-series`, `animation`).
     * El HTML server-side trae título, póster, género y tipo de cada ficha.
     */
    suspend fun category(category: String, page: Int): List<SearchResult> = withContext(Dispatchers.IO) {
        val url = if (page <= 1) "$HOST/$category" else "$HOST/$category?page=$page"
        val html = getText(url) ?: return@withContext emptyList()
        // Los datos vienen escapados dentro del payload RSC: se normalizan las comillas.
        val norm = html.replace("\\\"", "\"")
        val regex = Regex(
            "\"subjectId\":\"(\\d+)\",\"subjectType\":(\\d+),\"title\":\"((?:[^\"\\\\]|\\\\.)*?)\"" +
                "[\\s\\S]{0,600}?\"genre\":\"([^\"]*)\"" +
                "[\\s\\S]{0,2500}?\"cover\":\\{\"url\":\"([^\"]+)\"" +
                "[\\s\\S]{0,3000}?\"detailPath\":\"([^\"]+)\""
        )
        val out = ArrayList<SearchResult>()
        val seen = HashSet<String>()
        for (match in regex.findAll(norm)) {
            val slug = match.groupValues[6]
            if (!seen.add(slug)) continue
            val title = unescape(match.groupValues[3])
            val genre = match.groupValues[4]
            val cover = match.groupValues[5]
            val type = match.groupValues[2].toIntOrNull() ?: 0
            // Se descartan fichas de relleno (K-Pop, niños, música…).
            if (JUNK_GENRE.containsMatchIn(genre)) continue
            if (JUNK_TITLE.containsMatchIn(title)) continue
            // La categoría manda sobre el tipo: /animation es anime aunque venga como serie.
            val forcedKind = when (category) {
                "movies" -> "Película"
                "tv-series" -> "Serie"
                "animation" -> "Anime"
                else -> null
            }
            buildResult(title, slug, cover, genre, type, null, forcedKind)?.let { out += it }
        }
        out
    }

    // ------------------------------------------------------------------ ficha y play

    /** Ficha real (con temporadas/episodios) desde la API. */
    suspend fun detail(detailPath: String): M2Detail? = withContext(Dispatchers.IO) {
        val json = apiGet("$HOST/wefeed-h5api-bff/detail?detailPath=$detailPath") ?: return@withContext null
        val data = json.optJSONObject("data") ?: return@withContext null
        val subject = data.optJSONObject("subject") ?: return@withContext null
        val title = subject.optString("title").ifBlank { return@withContext null }
        val seasons = ArrayList<Pair<Int, Int>>()
        data.optJSONObject("resource")?.optJSONArray("seasons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val season = arr.optJSONObject(i) ?: continue
                seasons += season.optInt("se", 1) to season.optInt("maxEp", 0)
            }
        }
        M2Detail(
            title = title,
            posterUrl = subject.optJSONObject("cover")?.optString("url"),
            year = Regex("(\\d{4})").find(subject.optString("releaseDate"))?.groupValues?.get(1),
            overview = subject.optString("description").takeIf { it.isNotBlank() },
            kind = kindOf(subject.optInt("subjectType", 0), subject.optString("genre")),
            subjectId = subject.optString("subjectId"),
            seasons = seasons
        )
    }

    /** URL MP4 del episodio (prefiere 720p). */
    suspend fun playUrl(detailPath: String, subjectId: String, se: Int, ep: Int): String? =
        withContext(Dispatchers.IO) {
            val json = apiGet(
                "$HOST/wefeed-h5api-bff/subject/play?subjectId=$subjectId&se=$se&ep=$ep&detailPath=$detailPath",
                referer = "$HOST/player/$detailPath?ep=$ep&se=$se"
            ) ?: return@withContext null
            val streams: JSONArray = json.optJSONObject("data")?.optJSONArray("streams") ?: return@withContext null
            if (streams.length() == 0) return@withContext null
            var best: String? = null
            var bestScore = -1
            for (i in 0 until streams.length()) {
                val s = streams.optJSONObject(i) ?: continue
                val url = s.optString("url")
                if (url.isBlank()) continue
                val res = s.optString("resolutions").toIntOrNull() ?: 0
                val score = when {
                    res == 720 -> 1000
                    res in 360..1080 -> 500 - Math.abs(720 - res)
                    else -> 100
                }
                if (score > bestScore) {
                    bestScore = score
                    best = url
                }
            }
            best
        }

    // ------------------------------------------------------------------ utilidades

    private fun buildResult(
        title: String,
        slug: String,
        cover: String?,
        genre: String,
        type: Int,
        year: String?,
        forcedKind: String? = null
    ): SearchResult? {
        if (title.isBlank() || slug.isBlank()) return null
        return SearchResult(
            title = title,
            pageUrl = "$HOST/detail/$slug",
            posterUrl = cover?.takeIf { it.startsWith("http") },
            year = year,
            kind = forcedKind ?: kindOf(type, genre),
            genreSlugs = genre.split(',')
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() },
            sourceId = "m2",
            sourceLabel = "M2"
        )
    }

    private fun kindOf(type: Int, genre: String): String = when {
        genre.contains("Anime", ignoreCase = true) -> "Anime"
        type == 1 -> "Película"
        else -> "Serie"
    }

    private fun unescape(value: String): String =
        value.replace("\\\"", "\"").replace("\\n", " ").replace("\\/", "/").trim()

    /** Texto plano de una página. */
    suspend fun getText(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", SourceConfig.USER_AGENT)
                .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
                .header("Referer", "$HOST/")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        }.getOrNull()
    }

    private suspend fun apiGet(url: String, referer: String = "$HOST/"): JSONObject? =
        withContext(Dispatchers.IO) { requestJson("GET", url, null, referer) }

    private suspend fun apiPost(url: String, body: String): JSONObject? =
        withContext(Dispatchers.IO) { requestJson("POST", url, body, "$HOST/") }

    private fun requestJson(method: String, url: String, body: String?, referer: String): JSONObject? =
        runCatching {
            val bearer = ensureToken() ?: return null
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_UA)
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
                .header("Origin", HOST)
                .header("Referer", referer)
                .header("X-Client-Info", "{\"timezone\":\"America/Lima\"}")
                .header("X-Request-Lang", "es")
                .header("sec-ch-ua", "\"Chromium\";v=\"158\", \"Not.A/Brand\";v=\"24\", \"Google Chrome\";v=\"158\"")
                .header("sec-ch-ua-mobile", "?0")
                .header("sec-ch-ua-platform", "\"Windows\"")
                .header("Sec-Fetch-Site", "same-origin")
                .header("Sec-Fetch-Mode", "cors")
                .header("Sec-Fetch-Dest", "empty")
                .header("Authorization", "Bearer $bearer")
            if (method == "POST") {
                builder.post((body ?: "{}").toRequestBody(JSON))
            }
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) null else JSONObject(response.body?.string().orEmpty())
            }
        }.getOrNull()

    private fun bootstrap(): String? = runCatching {
        val seconds = System.currentTimeMillis() / 1000
        val reversed = seconds.toString().reversed()
        val md5 = MessageDigest.getInstance("MD5")
            .digest(reversed.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val request = Request.Builder()
            .url("$HOST/wefeed-h5api-bff/detail?detailPath=$BOOTSTRAP_PATH")
            .header("User-Agent", DESKTOP_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
            .header("Referer", "$HOST/")
            .header("Origin", HOST)
            .header("X-Client-Info", "{\"timezone\":\"America/Lima\"}")
            .header("X-Request-Lang", "es")
            .header("X-Client-Token", "$seconds,$md5")
            .build()
        client.newCall(request).execute().use { response ->
            val user = response.header("x-user") ?: return null
            JSONObject(user).optString("token").takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun ensureToken(): String? {
        val cached = token
        val fresh = System.currentTimeMillis() - tokenTime < 20 * 60 * 1000L
        if (cached != null && fresh) return cached
        val renewed = bootstrap()
        if (renewed != null) {
            token = renewed
            tokenTime = System.currentTimeMillis()
        }
        return renewed ?: token
    }

    private val JUNK_GENRE = Regex("K-Pop|Kids|Music|Variety|Talk|News|Sports|Trailer", RegexOption.IGNORE_CASE)
    private val JUNK_TITLE = Regex(
        "Minecraft|Blippi|Interview|Behind|Teaser|Trailer|Music Video|Full Episode|\\bMV\\b|" +
            "Reaction|Compilation|Shorts?\\b",
        RegexOption.IGNORE_CASE
    )
}
