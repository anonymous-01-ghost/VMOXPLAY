package com.appsmarttechnology.vmoxplay.data.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.vmox.enginee.model.CatalogItem
import com.vmox.enginee.playback.PlaybackAsset
import com.vmox.enginee.playback.PlaybackResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Headless WebView Video Sniffer (Exact Seekee Architecture: com.enzo.paulo / quan_function.postMessage).
 *
 * Loads a target web page in a background WebView, passes Cloudflare / JS challenges natively,
 * injects fetch/XHR and video element interception scripts, and communicates via JavaScriptInterface.
 */
class AndroidWebViewVideoSniffer(
    private val context: Context,
    override val sourceId: String = "123moviesfree",
    private val timeoutMs: Long = 15_000
) : PlaybackResolver {

    override suspend fun resolve(item: CatalogItem, episodeId: String?): PlaybackAsset? = withContext(Dispatchers.Main) {
        val targetUrl = episodeId ?: item.id
        if (!targetUrl.startsWith("https://", ignoreCase = true)) return@withContext null

        try {
            suspendCancellableCoroutine { continuation ->
                val mainHandler = Handler(Looper.getMainLooper())
                var isResolved = false
                var webView: WebView? = null

                fun cleanup() {
                    mainHandler.removeCallbacksAndMessages(null)
                    runCatching {
                        webView?.stopLoading()
                        webView?.destroy()
                    }
                    webView = null
                }

                val timeoutRunnable = Runnable {
                    if (!isResolved) {
                        isResolved = true
                        cleanup()
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                }

                mainHandler.postDelayed(timeoutRunnable, timeoutMs)

                fun notifyResolved(url: String, title: String) {
                    if (isResolved) return
                    isResolved = true
                    cleanup()
                    val secureUrl = if (url.startsWith("http://", ignoreCase = true)) {
                        url.replaceFirst("http://", "https://", ignoreCase = true)
                    } else {
                        url
                    }
                    val isM3u8 = secureUrl.contains(".m3u8", ignoreCase = true)
                    val mimeType = if (isM3u8) "application/x-mpegURL" else "video/mp4"

                    mainHandler.post {
                        if (continuation.isActive) {
                            continuation.resume(
                                PlaybackAsset(
                                    url = secureUrl,
                                    mimeType = mimeType,
                                    title = title
                                )
                            )
                        }
                    }
                }

                val client = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        view?.evaluateJavascript("""
                            (function() {
                                try {
                                    // Seekee JS Bridge method: intercept fetch and XHR
                                    const origFetch = window.fetch;
                                    window.fetch = async function(...args) {
                                        const res = await origFetch.apply(this, args);
                                        const u = res.url;
                                        if (u && (u.includes('.m3u8') || u.includes('.mp4'))) {
                                            if (window.quan_function) {
                                                window.quan_function.postMessage(u);
                                            }
                                        }
                                        return res;
                                    };

                                    // Scan video elements & sources
                                    var videos = document.querySelectorAll('video, source');
                                    for(var i=0; i<videos.length; i++) {
                                        var src = videos[i].src || videos[i].getAttribute('src');
                                        if(src && (src.includes('.m3u8') || src.includes('.mp4'))) {
                                            if (window.quan_function) {
                                                window.quan_function.postMessage(src);
                                            }
                                        }
                                        videos[i].play();
                                    }

                                    // Click play buttons
                                    var btns = document.querySelectorAll('.play-btn, .jw-display-icon-container, [id*="play"], [class*="play"], iframe');
                                    for(var j=0; j<btns.length; j++) { btns[j].click(); }
                                } catch(e) {}
                            })();
                        """.trimIndent(), null)
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val url = request?.url?.toString() ?: return super.shouldInterceptRequest(view, request)
                        if (isVideoUrl(url)) {
                            notifyResolved(url, item.title)
                        }
                        return super.shouldInterceptRequest(view, request)
                    }
                }

                try {
                    val wv = WebView(context.applicationContext)
                    webView = wv
                    wv.settings.javaScriptEnabled = true
                    wv.settings.domStorageEnabled = true
                    wv.settings.userAgentString = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

                    // Seekee JavaScript Interface Bridge
                    wv.addJavascriptInterface(object {
                        @android.webkit.JavascriptInterface
                        fun postMessage(msg: String) {
                            if (isVideoUrl(msg)) {
                                notifyResolved(msg, item.title)
                            }
                        }
                    }, "quan_function")

                    wv.webViewClient = client
                    wv.loadUrl(targetUrl)
                } catch (e: Exception) {
                    if (!isResolved) {
                        isResolved = true
                        cleanup()
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                }

                continuation.invokeOnCancellation {
                    mainHandler.post { cleanup() }
                }
            }
        } catch (t: Throwable) {
            null
        }
    }

    private fun isVideoUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.contains("googleads") || lower.contains("doubleclick") || lower.contains("analytics")) return false
        return lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains("/hls/") || lower.contains("master.m3u8") || lower.contains("index.m3u8")
    }
}
