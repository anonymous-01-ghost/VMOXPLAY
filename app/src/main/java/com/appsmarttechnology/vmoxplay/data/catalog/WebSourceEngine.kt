package com.appsmarttechnology.vmoxplay.data.catalog

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import com.appsmarttechnology.vmoxplay.data.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONTokener
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Búsqueda en las páginas de la plataforma Next.js usando el WebView.
 *
 * Su API está protegida (Cloudflare + firma del cliente), así que se usa el propio
 * navegador: se abre `/search?keyword=…`, se espera a que React pinte y se leen los
 * enlaces `/detail/…` del DOM.
 */
class WebSourceEngine(private val webView: WebView) {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun search(source: Source, query: String, timeoutMs: Long = 14_000): List<SearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://${source.domain}${source.searchPath}$encoded"

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.userAgentString = com.appsmarttechnology.vmoxplay.data.SourceConfig.USER_AGENT

        if (!loadAndWait(url, timeoutMs)) {
            Log.d(TAG, "${source.label}: no cargó $url")
            return emptyList()
        }

        // La página pinta los resultados con JavaScript después del onPageFinished.
        delay(4_000)

        val script = EXTRACT_JS.replace(
            "__PATHS__",
            org.json.JSONArray(source.detailPaths).toString()
        )
        val raw = awaitJavascript(script) ?: return emptyList()
        Log.d(TAG, "${source.label}: JS -> ${raw.take(200)}")
        return parse(raw, source, query)
    }

    private suspend fun loadAndWait(url: String, timeoutMs: Long): Boolean =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                val done = AtomicBoolean(false)
                val handler = Handler(Looper.getMainLooper())

                fun finish(result: Boolean) {
                    if (done.compareAndSet(false, true)) {
                        handler.removeCallbacksAndMessages(null)
                        continuation.resume(result)
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        finish(true)
                    }
                }
                handler.postDelayed({ finish(false) }, timeoutMs)
                webView.loadUrl(url)
            }
        }

    private suspend fun awaitJavascript(script: String): String? =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                webView.evaluateJavascript(script) { value ->
                    continuation.resume(if (value == null || value == "null") null else value)
                }
            }
        }

    private fun parse(
        rawJsValue: String,
        source: Source,
        query: String? = null
    ): List<SearchResult> {
        val jsonText = runCatching {
            if (rawJsValue.startsWith("\"")) {
                (JSONTokener(rawJsValue).nextValue() as? String) ?: ""
            } else {
                rawJsValue
            }
        }.getOrNull() ?: return emptyList()

        val root = runCatching { JSONTokener(jsonText).nextValue() }.getOrNull()
        val array = when (root) {
            is JSONArray -> root
            is org.json.JSONObject -> {
                Log.d(
                    TAG,
                    "${source.label}: url=${root.optString("u")} title=${root.optString("t")} " +
                        "len=${root.optInt("len")} body=${root.optString("b").take(120)}"
                )
                root.optJSONArray("items") ?: JSONArray()
            }
            else -> JSONArray()
        }

        val results = ArrayList<SearchResult>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val url = item.optString("u")
            val rawTitle = item.optString("t").trim()
            if (url.isBlank() || rawTitle.isBlank()) continue
            val title = rawTitle
                .replace(Regex("^(?:pel[ií]culas?|series?|ver)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { rawTitle }
            if (query != null && !matchesQuery(title, query)) continue
            val lowerUrl = url.lowercase()
            val isSeries = lowerUrl.contains("/tv/") ||
                lowerUrl.contains("/serie") ||
                lowerUrl.contains("/shows/")
            val year = Regex("(19|20)\\d{2}").find(title)?.value
            results += SearchResult(
                title = title,
                pageUrl = url,
                posterUrl = item.optString("p").ifBlank { null },
                year = year,
                kind = if (isSeries) "Serie" else "Película",
                sourceId = source.id,
                sourceLabel = source.label
            )
        }
        return results
    }

    private fun matchesQuery(title: String, query: String): Boolean {
        val haystack = java.text.Normalizer
            .normalize(title.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val words = java.text.Normalizer
            .normalize(query.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(' ')
            .filter { it.length >= 2 }
        if (words.isEmpty()) return true
        return words.all { haystack.contains(it) }
    }

    private companion object {
        const val TAG = "VMOXWeb"

        /** Lee las tarjetas de resultado según los [Source.detailPaths] de cada página. */
        const val EXTRACT_JS = """
            (function(){
              var paths=__PATHS__;
              var out=[];
              var seen={};
              var links=document.querySelectorAll('a[href]');
              for(var i=0;i<links.length;i++){
                var a=links[i];
                var href=a.href;
                if(!href||seen[href])continue;
                var matched=false;
                for(var p=0;p<paths.length;p++){if(href.indexOf(paths[p])>=0){matched=true;break;}}
                if(!matched)continue;
                seen[href]=1;
                var img=a.querySelector('img');
                var title=(a.getAttribute('aria-label')||a.getAttribute('title')||(img&&img.getAttribute('alt'))||a.innerText||'').replace(/\s+/g,' ').trim();
                if(!title)continue;
                var poster=img?(img.getAttribute('data-src')||img.getAttribute('data-original')||img.src||''):'';
                out.push({u:href,t:title,p:poster});
                if(out.length>=40)break;
              }
              var body=document.body?document.body.innerText:'';
              return JSON.stringify({
                u: location.href,
                t: document.title,
                len: body.length,
                b: body.slice(0,200).replace(/\s+/g,' '),
                items: out
              });
            })()
        """
    }
}
