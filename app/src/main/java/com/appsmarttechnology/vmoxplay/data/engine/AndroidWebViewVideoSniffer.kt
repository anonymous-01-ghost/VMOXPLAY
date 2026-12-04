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
 * Headless WebView Video Sniffer (style of Seekee / Cloudstream / Web Video Caster).
 *
 * Loads a web page in a background WebView, passes Cloudflare / JS challenges natively,
 * intercepts network requests for .m3u8 or .mp4 video stream URLs, and returns a PlaybackAsset.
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

                val client = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        view?.evaluateJavascript("""
                            (function() {
                                try {
                                    var videos = document.querySelectorAll('video');
                                    for(var i=0; i<videos.length; i++) { videos[i].play(); }
                                    var buttons = document.querySelectorAll('.play-btn, .jw-display-icon-container, [id*="play"], [class*="play"]');
                                    for(var j=0; j<buttons.length; j++) { buttons[j].click(); }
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
                            val secureUrl = if (url.startsWith("http://", ignoreCase = true)) {
                                url.replaceFirst("http://", "https://", ignoreCase = true)
                            } else {
                                url
                            }

                            val isM3u8 = secureUrl.contains(".m3u8", ignoreCase = true)
                            val mimeType = if (isM3u8) "application/x-mpegURL" else "video/mp4"

                            mainHandler.post {
                                if (!isResolved) {
                                    isResolved = true
                                    cleanup()
                                    if (continuation.isActive) {
                                        continuation.resume(
                                            PlaybackAsset(
                                                url = secureUrl,
                                                mimeType = mimeType,
                                                title = item.title
                                            )
                                        )
                                    }
                                }
                            }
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
