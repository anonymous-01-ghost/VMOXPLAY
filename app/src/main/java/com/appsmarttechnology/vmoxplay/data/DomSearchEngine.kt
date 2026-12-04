package com.appsmarttechnology.vmoxplay.data

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONTokener
import java.net.URLEncoder

/**
 * Búsqueda mediante un WebView real.
 *
 * Carga `/?s=consulta` en el sitio, espera a que el JavaScript pinte los resultados
 * y los extrae del DOM. Funciona también con sitios que no devuelven HTML útil.
 */
class DomSearchEngine(private val webView: WebView) {

    private val handler = Handler(Looper.getMainLooper())
    private var activePoll: Runnable? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun configure() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadsImagesAutomatically = false
        settings.blockNetworkImage = true
        settings.userAgentString = SourceConfig.USER_AGENT
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

        webView.setBackgroundColor(0)
        webView.webViewClient = object : WebViewClient() {}
    }

    suspend fun search(query: String): List<SearchResult> {
        val deferred = CompletableDeferred<List<SearchResult>>()

        handler.post {
            activePoll?.let { handler.removeCallbacks(it) }

            var attempts = 0
            lateinit var poll: Runnable
            poll = object : Runnable {
                override fun run() {
                    if (deferred.isCompleted) return
                    attempts += 1
                    webView.evaluateJavascript(EXTRACT_SCRIPT) { raw ->
                        val results = parse(raw)
                        if (results.isNotEmpty()) {
                            if (!deferred.isCompleted) deferred.complete(results)
                        } else if (attempts < MAX_ATTEMPTS) {
                            handler.postDelayed(this, POLL_INTERVAL_MS)
                        } else if (!deferred.isCompleted) {
                            deferred.complete(emptyList())
                        }
                    }
                }
            }

            activePoll = poll
            webView.loadUrl(searchUrl(query))
            handler.postDelayed(poll, FIRST_DELAY_MS)
        }

        return withTimeoutOrNull(TIMEOUT_MS) { deferred.await() } ?: emptyList()
    }

    fun release() {
        activePoll?.let { handler.removeCallbacks(it) }
        activePoll = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun searchUrl(query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return "${SourceConfig.BASE_URL}/?s=$encoded"
    }

    private fun parse(raw: String?): List<SearchResult> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        val json = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
            ?: return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()

        val results = ArrayList<SearchResult>()
        val seen = HashSet<String>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val pageUrl = item.optString("u")
            if (pageUrl.isBlank() || !seen.add(pageUrl)) continue
            results += SearchResult(
                title = item.optString("t").ifBlank { "Sin título" },
                pageUrl = pageUrl,
                posterUrl = item.optString("p").ifBlank { null },
                year = item.optString("y").ifBlank { null },
                kind = item.optString("k").ifBlank { "Película" }
            )
        }
        return results
    }

    companion object {
        private const val FIRST_DELAY_MS = 1_500L
        private const val POLL_INTERVAL_MS = 600L
        private const val MAX_ATTEMPTS = 34
        private const val TIMEOUT_MS = 25_000L

        private const val EXTRACT_SCRIPT = """
        (function () {
          try {
            var out = [];
            var seen = {};
            var links = document.querySelectorAll('a[href]');
            for (var i = 0; i < links.length; i++) {
              var a = links[i];
              var raw = a.getAttribute('href') || '';
              var isSerie = raw.indexOf('/serie/') >= 0;
              var isMovie = raw.indexOf('/pelicula/') >= 0;
              if (!isSerie && !isMovie) continue;
              var abs = a.href || raw;
              if (!abs || seen[abs]) continue;
              seen[abs] = 1;
              var img = a.querySelector('img');
              var title = (a.getAttribute('title') || (img && img.getAttribute('alt')) || a.textContent || '');
              title = title.replace(/\s+/g, ' ').trim();
              if (!title) title = 'Sin titulo';
              var poster = '';
              if (img) {
                poster = img.getAttribute('data-src') || img.getAttribute('data-lazy-src') || img.getAttribute('data-original') || img.getAttribute('src') || '';
              }
              var year = '';
              var match = title.match(/\((19|20)\d{2}\)/);
              if (match) year = match[0].replace('(', '').replace(')', '');
              out.push({ t: title, u: abs, p: poster, y: year, k: isSerie ? 'Serie' : 'Pelicula' });
              if (out.length >= 60) break;
            }
            return JSON.stringify(out);
          } catch (e) {
            return '[]';
          }
        })()
        """
    }
}
