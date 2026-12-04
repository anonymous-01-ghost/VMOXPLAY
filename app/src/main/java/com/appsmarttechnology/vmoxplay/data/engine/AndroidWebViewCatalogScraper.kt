package com.appsmarttechnology.vmoxplay.data.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import com.vmox.enginee.model.CatalogItem
import com.vmox.enginee.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class AndroidWebViewCatalogScraper(
    private val context: Context,
    private val baseUrl: String = "https://ww8.123moviesfree.net"
) {
    suspend fun fetchCatalog(queryText: String? = null): List<CatalogItem> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val mainHandler = Handler(Looper.getMainLooper())
            var webView: WebView? = null
            var isFinished = false

            val targetUrl = if (queryText.isNullOrBlank()) {
                baseUrl
            } else {
                "$baseUrl/search?s=${encode(queryText)}"
            }

            val timeoutRunnable = Runnable {
                if (!isFinished) {
                    isFinished = true
                    runCatching { webView?.destroy() }
                    if (continuation.isActive) {
                        continuation.resume(emptyList())
                    }
                }
            }
            mainHandler.postDelayed(timeoutRunnable, 15_000)

            val client = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript("""
                        (function() {
                            var items = [];
                            var anchors = document.querySelectorAll('a');
                            for(var i=0; i<anchors.length; i++) {
                                var a = anchors[i];
                                var href = a.href;
                                var title = a.title || a.innerText || '';
                                var img = a.querySelector('img');
                                var poster = img ? (img.src || img.getAttribute('data-src') || '') : '';
                                if(href && title.trim().length > 1 && !href.includes('/search') && !title.includes('Search Results')) {
                                    items.push({href: href, title: title.trim(), poster: poster});
                                }
                            }
                            return JSON.stringify(items);
                        })();
                    """.trimIndent()) { htmlJson ->
                        if (!isFinished) {
                            isFinished = true
                            mainHandler.removeCallbacksAndMessages(null)
                            runCatching { webView?.destroy() }

                            val parsedItems = parseCatalogFromJson(htmlJson, baseUrl)
                            if (continuation.isActive) {
                                continuation.resume(parsedItems)
                            }
                        }
                    }
                }
            }

            try {
                val wv = WebView(context.applicationContext)
                webView = wv
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.webViewClient = client
                wv.loadUrl(targetUrl)
            } catch (e: Exception) {
                if (!isFinished) {
                    isFinished = true
                    mainHandler.removeCallbacksAndMessages(null)
                    if (continuation.isActive) {
                        continuation.resume(emptyList())
                    }
                }
            }

            continuation.invokeOnCancellation {
                mainHandler.post {
                    runCatching { webView?.destroy() }
                }
            }
        }
    }

    private fun parseCatalogFromJson(jsonString: String?, baseUrl: String): List<CatalogItem> {
        if (jsonString.isNullOrBlank() || jsonString == "null") return emptyList()
        val results = mutableListOf<CatalogItem>()
        try {
            val cleaned = jsonString.trim().removePrefix("\"").removeSuffix("\"").replace("\\\"", "\"")
            val entryRegex = Regex("""\{"href":"([^"]+)","title":"([^"]+)","poster":"([^"]*)"\}""")
            entryRegex.findAll(cleaned).forEach { match ->
                val href = match.groupValues[1]
                val title = match.groupValues[2].replace("\\u0027", "'").replace("\\\"", "\"")
                val poster = match.groupValues[3]

                if (title.length > 1 && !title.contains("Search Results", ignoreCase = true) && !results.any { it.id == href }) {
                    val kind = if (href.contains("/tv/") || href.contains("/series/")) MediaKind.SERIES else MediaKind.MOVIE
                    results.add(
                        CatalogItem(
                            id = href,
                            sourceId = "123moviesfree",
                            title = title,
                            kind = kind,
                            description = "Película $title desde la web oficial",
                            releaseYear = 2024,
                            posterUrl = poster.takeIf { it.startsWith("http") }
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // fallback
        }
        return results.distinctBy { it.id }
    }

    private fun encode(value: String): String = buildString {
        value.encodeToByteArray().forEach { byte ->
            val code = byte.toInt() and 0xff
            val char = code.toChar()
            if (char.isLetterOrDigit() && code < 128 || char in "-_.~") append(char)
            else if (char == ' ') append("%20")
            else {
                val hex = "0123456789ABCDEF"
                append('%')
                append(hex[code ushr 4])
                append(hex[code and 0x0f])
            }
        }
    }
}
