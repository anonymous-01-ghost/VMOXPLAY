package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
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
    private const val MIRROR = "https://movieboxhd.net"

    /** Ficha usada solo para obtener el token de invitado. */
    private const val BOOTSTRAP_PATH = "skip-and-loafer-qlyrToMa"

    /** UA de escritorio: el play de la API solo entrega streams si las cabeceras
     *  parecen de un navegador real (sec-ch-ua, Sec-Fetch-*…). */
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"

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
        val seasons: List<Pair<Int, Int>>,
        val episodesLabel: String?
    )

    /** Busca en M2Box y clasifica cada ficha (película / serie / anime). */
    suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val url = "$HOST/search?q=" + URLEncoder.encode(query, "UTF-8")
        val html = getText(url)
        android.util.Log.d("VMOXM2", "search html=${html?.length ?: -1} url=$url")
        if (html == null) return@withContext emptyList()
        val paths = Regex("href=\"(/detail/[^\"]+)\"")
            .findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .take(12)
            .toList()
        android.util.Log.d("VMOXM2", "paths=${paths.size}")
        if (paths.isEmpty()) return@withContext emptyList()

        // Se pide la ficha de cada resultado para conocer tipo y póster.
        coroutineScope {
            paths.map { rel ->
                async {
                    val detailPath = rel.removePrefix("/detail/")
                    val detail = detail(detailPath) ?: return@async null
                    SearchResult(
                        title = detail.title,
                        pageUrl = "$HOST$rel",
                        posterUrl = detail.posterUrl,
                        year = detail.year,
                        kind = detail.kind,
                        sourceId = "m2",
                        sourceLabel = "M2",
                        genreSlugs = emptyList()
                    )
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** Ficha real (con temporadas/episodios) desde la API. */
    suspend fun detail(detailPath: String): M2Detail? = withContext(Dispatchers.IO) {
        val json = apiGet("$HOST/wefeed-h5api-bff/detail?detailPath=$detailPath")
        android.util.Log.d("VMOXM2", "detail $detailPath -> ${json != null}")
        if (json == null) return@withContext null
        val data = json.optJSONObject("data") ?: return@withContext null
        val subject = data.optJSONObject("subject") ?: return@withContext null
        val title = subject.optString("title").ifBlank { return@withContext null }
        val cover = subject.optJSONObject("cover")?.optString("url")
        val genre = subject.optString("genre")
        val type = subject.optInt("subjectType", 0)
        val kind = when {
            type == 1 -> "Película"
            genre.contains("Anime", ignoreCase = true) -> "Anime"
            else -> "Serie"
        }
        val seasons = ArrayList<Pair<Int, Int>>()
        data.optJSONObject("resource")?.optJSONArray("seasons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val season = arr.optJSONObject(i) ?: continue
                seasons += season.optInt("se", 1) to season.optInt("maxEp", 0)
            }
        }
        // Año desde releaseDate (YYYY-MM-DD)
        val year = Regex("(\\d{4})").find(subject.optString("releaseDate"))?.groupValues?.get(1)
        M2Detail(
            title = title,
            posterUrl = cover,
            year = year,
            overview = subject.optString("description").takeIf { it.isNotBlank() },
            kind = kind,
            subjectId = subject.optString("subjectId"),
            seasons = seasons,
            episodesLabel = seasons.firstOrNull()?.let { "T${it.first} · ${it.second} eps" }
        )
    }

    /** URL MP4 del episodio (la mejor calidad disponible, ≤720p si se puede). */
    suspend fun playUrl(detailPath: String, subjectId: String, se: Int, ep: Int): String? =
        withContext(Dispatchers.IO) {
            val json = apiGet(
                "$HOST/wefeed-h5api-bff/subject/play?subjectId=$subjectId&se=$se&ep=$ep&detailPath=$detailPath",
                referer = "$HOST/player/$detailPath?ep=$ep&se=$se"
            ) ?: return@withContext null
            android.util.Log.d("VMOXM2", "play json=${json.toString().take(160)}")
            val streams: JSONArray = json.optJSONObject("data")?.optJSONArray("streams") ?: return@withContext null
            if (streams.length() == 0) return@withContext null
            var best: JSONObject? = null
            var bestRes = -1
            for (i in 0 until streams.length()) {
                val s = streams.optJSONObject(i) ?: continue
                val url = s.optString("url")
                if (url.isBlank()) continue
                val res = s.optString("resolutions").toIntOrNull() ?: 0
                // Preferimos 720p; si no hay, la mayor por debajo y luego la menor.
                val score = when {
                    res == 720 -> 1000
                    res in 360..1080 -> 500 - Math.abs(720 - res)
                    else -> 100
                }
                if (score > bestRes) {
                    bestRes = score
                    best = s
                }
            }
            best?.optString("url")?.takeIf { it.isNotBlank() }
        }

    /** Texto plano de una página (para búsqueda / galerías). */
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

    // ---------------------------------------------------------------------

    private suspend fun apiGet(url: String, referer: String = "$HOST/"): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val bearer = ensureToken() ?: return@withContext null
            val request = Request.Builder()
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
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else JSONObject(response.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    private fun bootstrap(): String? = runCatching {
        val seconds = System.currentTimeMillis() / 1000
        val reversed = seconds.toString().reversed()
        val md5 = MessageDigest.getInstance("MD5")
            .digest(reversed.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val request = Request.Builder()
            .url("$HOST/wefeed-h5api-bff/detail?detailPath=$BOOTSTRAP_PATH")
            .header("User-Agent", SourceConfig.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
            .header("Referer", "$HOST/")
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
}
