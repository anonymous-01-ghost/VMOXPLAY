package com.appsmarttechnology.vmoxplay

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit

/**
 * Pantalla 2: el reproductor.
 *
 * Abre la ficha en un WebView invisible (1x1), intercepta la petición del vídeo
 * real (.mp4 / .m3u8 / .mpd) y lo entrega a ExoPlayer con las cabeceras correctas
 * para evitar el error 403.
 */
@UnstableApi
class PlayerActivity : AppCompatActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var webView: WebView
    private lateinit var loadingPanel: LinearLayout
    private lateinit var errorPanel: LinearLayout
    private lateinit var txtLoadingDetail: TextView
    private lateinit var txtError: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private var pageUrl: String = ""
    private var pageTitle: String = ""
    private var lastLoadedUrl: String? = null
    private var videoFound = false
    private var iframeHops = 0
    private var probeAttempts = 0
    private var resumeOnStart = false

    private val probeRunnable = object : Runnable {
        override fun run() {
            if (videoFound || isFinishing || isDestroyed) return
            probeAttempts += 1
            if (probeAttempts > MAX_PROBES) return
            runCatching { webView.evaluateJavascript(PROBE_SCRIPT, null) }
            handler.postDelayed(this, PROBE_INTERVAL_MS)
        }
    }

    private val timeoutRunnable = Runnable {
        if (!videoFound && !isFinishing) {
            fail("No se detectó ningún vídeo en esta ficha.\n\nPuede que el sitio use un reproductor dinámico (blob) o que haya cambiado su estructura.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pageUrl = intent.getStringExtra(EXTRA_PAGE_URL).orEmpty()
        if (pageUrl.isBlank()) {
            finish()
            return
        }
        pageTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        setContentView(R.layout.activity_player)
        playerView = findViewById(R.id.playerView)
        webView = findViewById(R.id.hiddenWebView)
        loadingPanel = findViewById(R.id.loadingPanel)
        errorPanel = findViewById(R.id.errorPanel)
        txtLoadingDetail = findViewById(R.id.txtLoadingDetail)
        txtError = findViewById(R.id.txtError)

        txtLoadingDetail.text = if (pageTitle.isBlank()) {
            "Abriendo la ficha…"
        } else {
            "Abriendo: $pageTitle"
        }

        findViewById<Button>(R.id.btnRetry).setOnClickListener { startFishing(reload = true) }
        findViewById<Button>(R.id.btnBrowser).setOnClickListener { openInBrowser() }
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }

        enterImmersiveMode()
        setupPlayer()
        setupWebView()
        startFishing(reload = false)
    }

    // ---------------------------------------------------------------- Reproductor

    private fun setupPlayer() {
        player = ExoPlayer.Builder(this).build().also { exoPlayer ->
            exoPlayer.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (isFinishing) return
                    Log.w(TAG, "Error de reproducción: ${error.errorCodeName}", error)
                    fail("No se pudo reproducir esta fuente (${error.errorCodeName}).\n\nPrueba a recargar la ficha o abre la página en el navegador.")
                }
            })
        }
        playerView.player = player
    }

    private fun playNative(videoUrl: String) {
        // El CDN suele validar el Referer del reproductor que acaba de pedir el vídeo.
        val currentUrl = webView.url ?: lastLoadedUrl ?: pageUrl
        val referer = SourceConfig.refererFor(currentUrl)
        val cookie = runCatching { CookieManager.getInstance().getCookie(videoUrl) }.getOrNull()

        val headers = buildMap {
            put("User-Agent", SourceConfig.USER_AGENT)
            put("Referer", referer)
            put("Origin", referer.removeSuffix("/"))
            put("Accept", "*/*")
            if (!cookie.isNullOrBlank()) put("Cookie", cookie)
        }

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(SourceConfig.USER_AGENT)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        val mediaItem = MediaItem.fromUri(videoUrl)
        val source = when {
            videoUrl.contains(".m3u8", ignoreCase = true) ->
                HlsMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)

            videoUrl.contains(".mpd", ignoreCase = true) ->
                DashMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)

            else ->
                ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        }

        Log.d(TAG, "Reproduciendo fuente: $videoUrl")
        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
    }

    // ---------------------------------------------------------------- Pesca

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        settings.loadsImagesAutomatically = false
        settings.blockNetworkImage = true
        settings.userAgentString = SourceConfig.USER_AGENT
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.allowFileAccess = false
        settings.allowContentAccess = false

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.addJavascriptInterface(VideoBridge(), "VmoxBridge")
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) WebView.setWebContentsDebuggingEnabled(true)

        webView.webViewClient = object : WebViewClient() {

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                val url = request.url.toString()

                // El player rechaza peticiones sin Referer de la web y WebView no deja
                // fijar esa cabecera: se descarga con OkHttp y se le sirve el HTML.
                if (request.isForMainFrame && url.contains("player.pelisplustv.online")) {
                    proxyDocument(url)?.let { return it }
                }

                if (isVideoUrl(url)) {
                    Log.d(TAG, "Vídeo detectado: $url")
                }
                if (!request.isForMainFrame && isVideoUrl(url)) {
                    runOnUiThread { onVideoDetected(url) }
                    // Corta la descarga en el WebView: el vídeo lo carga ExoPlayer.
                    return WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        ByteArrayInputStream(ByteArray(0))
                    )
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                Log.d(TAG, "Página cargada: $url")
                runCatching { view.evaluateJavascript(PROBE_SCRIPT, null) }
                handler.removeCallbacks(probeRunnable)
                handler.postDelayed(probeRunnable, 1_200)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: android.webkit.WebResourceError
            ) {
                super.onReceivedError(view, request, error)
                Log.w(TAG, "ERROR ${error.errorCode} ${error.description} en ${request.url}")
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                // Evita salir a apps externas o tiendas desde los anuncios.
                return url.startsWith("intent:") ||
                    url.startsWith("market:") ||
                    url.startsWith("tg:") ||
                    url.startsWith("whatsapp:")
            }
        }
    }

    /** Descarga el documento con las cabeceras del navegador para saltar el bloqueo por Referer. */
    private fun proxyDocument(url: String): WebResourceResponse? = runCatching {
        val cookie = CookieManager.getInstance().getCookie(url)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SourceConfig.USER_AGENT)
            .header("Referer", SourceConfig.BASE_URL + "/")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "es-ES,es;q=0.9")
            .apply { if (!cookie.isNullOrBlank()) header("Cookie", cookie) }
            .build()

        httpClient.newCall(request).execute().use { response ->
            val bytes = response.body?.bytes() ?: return null
            Log.d(TAG, "PROXY $url -> ${response.code} ${bytes.size} bytes")
            WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(bytes))
        }
    }.getOrNull()

    private fun startFishing(reload: Boolean) {
        videoFound = false
        iframeHops = 0
        probeAttempts = 0
        resumeOnStart = false
        player.stop()
        player.clearMediaItems()

        errorPanel.visibility = View.GONE
        loadingPanel.visibility = View.VISIBLE

        handler.removeCallbacks(probeRunnable)
        handler.removeCallbacks(timeoutRunnable)

        if (reload) {
            loadPage(lastLoadedUrl ?: pageUrl)
            scheduleProbes()
            return
        }

        // Primero se pide la URL del reproductor incrustado; si no existe,
        // se carga la ficha tal cual y se deja trabajar al sniffer.
        lifecycleScope.launch {
            val playerUrl = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.playbackUrl(pageUrl) }.getOrNull()
            }
            if (videoFound || isFinishing || isDestroyed) return@launch

            lastLoadedUrl = playerUrl ?: pageUrl
            Log.d(TAG, "PAGE=$pageUrl PLAYER=$playerUrl LOAD=${lastLoadedUrl}")
            txtLoadingDetail.text = if (playerUrl != null) {
                "Abriendo el reproductor incrustado…"
            } else {
                "Abriendo la ficha…"
            }
            webView.loadUrl(lastLoadedUrl!!)
            scheduleProbes()
        }
    }

    /**
     * Los reproductores incrustados rechazan la carga directa si no viene de la web.
     * WebView permite enviar cabeceras en la petición principal.
     */
    private fun loadPage(url: String, referer: String = SourceConfig.BASE_URL + "/") {
        val headers = mapOf(
            "Referer" to referer,
            "Accept-Language" to "es-ES,es;q=0.9"
        )
        webView.loadUrl(url, headers)
    }

    private fun scheduleProbes() {
        handler.postDelayed(probeRunnable, 1_500)
        handler.postDelayed(timeoutRunnable, PICK_TIMEOUT_MS)
    }

    private fun onVideoDetected(url: String) {
        if (videoFound || isFinishing) return
        if (!isVideoUrl(url)) return
        videoFound = true

        handler.removeCallbacks(probeRunnable)
        handler.removeCallbacks(timeoutRunnable)
        runCatching { webView.stopLoading() }

        errorPanel.visibility = View.GONE
        loadingPanel.visibility = View.GONE
        playNative(url)

        // El WebView ya no hace falta: al vaciarlo se evita que su reproductor
        // siga sonando por detrás del reproductor nativo.
        handler.postDelayed({
            if (videoFound && !isFinishing) {
                runCatching {
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                }
            }
        }, 2_500)
    }

    private inner class VideoBridge {
        @JavascriptInterface
        fun report(url: String?) {
            if (url.isNullOrBlank()) return
            runOnUiThread { if (!videoFound && isVideoUrl(url)) onVideoDetected(url) }
        }

        @JavascriptInterface
        fun iframe(url: String?) {
            if (url.isNullOrBlank()) return
            runOnUiThread { followIframe(url) }
        }
    }

    /** Si la ficha incrusta el reproductor en un iframe, entra una o dos veces. */
    private fun followIframe(url: String) {
        if (videoFound || iframeHops >= MAX_IFRAME_HOPS) return
        val target = url.substringBefore("#")
        if (!target.startsWith("http", ignoreCase = true)) return
        if (isVideoUrl(target)) {
            onVideoDetected(target)
            return
        }
        if (sameHost(target, pageUrl)) return
        iframeHops += 1
        Log.d(TAG, "IFRAME hop $iframeHops -> $target")
        txtLoadingDetail.text = "Accediendo al reproductor incrustado…"
        loadPage(target, lastLoadedUrl ?: pageUrl)
    }

    private fun isVideoUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("data:") || lower.startsWith("blob:")) return false
        if (AD_HOSTS.any { lower.contains(it) }) return false
        return lower.contains(".m3u8") ||
            lower.contains(".mp4") ||
            lower.contains(".mpd") ||
            lower.contains(".webm") ||
            lower.contains(".mkv")
    }

    private fun sameHost(first: String, second: String): Boolean {
        val hostA = runCatching { Uri.parse(first).host }.getOrNull()
        val hostB = runCatching { Uri.parse(second).host }.getOrNull()
        return hostA != null && hostA == hostB
    }

    // ---------------------------------------------------------------- UI

    private fun fail(message: String) {
        loadingPanel.visibility = View.GONE
        errorPanel.visibility = View.VISIBLE
        txtError.text = message
        handler.removeCallbacks(probeRunnable)
        handler.removeCallbacks(timeoutRunnable)
    }

    private fun openInBrowser() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(pageUrl))
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(this, "No hay un navegador disponible.", Toast.LENGTH_SHORT).show()
            }
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------------------------------------------------------------- Ciclo de vida

    override fun onStart() {
        super.onStart()
        if (::player.isInitialized && resumeOnStart) {
            player.play()
        }
    }

    override fun onStop() {
        super.onStop()
        if (::player.isInitialized) {
            resumeOnStart = player.playWhenReady
            player.pause()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::player.isInitialized) {
            player.release()
        }
        if (::webView.isInitialized) {
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.removeJavascriptInterface("VmoxBridge")
                webView.destroy()
            }
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PAGE_URL = "com.appsmarttechnology.vmoxplay.PAGE_URL"
        const val EXTRA_TITLE = "com.appsmarttechnology.vmoxplay.TITLE"

        private const val TAG = "VMOXPlayer"

        private const val PICK_TIMEOUT_MS = 32_000L
        private const val PROBE_INTERVAL_MS = 2_500L
        private const val MAX_PROBES = 14
        private const val MAX_IFRAME_HOPS = 2

        private val AD_HOSTS = listOf(
            "doubleclick",
            "googlesyndication",
            "googleads",
            "adserver",
            "/ads/",
            "/banners/"
        )

        private const val PROBE_SCRIPT = """
        (function () {
          try {
            function looksVideo(value) {
              if (!value) return false;
              var text = String(value).toLowerCase();
              if (text.indexOf('data:') === 0 || text.indexOf('blob:') === 0) return false;
              return text.indexOf('.m3u8') >= 0 ||
                text.indexOf('.mp4') >= 0 ||
                text.indexOf('.mpd') >= 0 ||
                text.indexOf('.webm') >= 0 ||
                text.indexOf('.mkv') >= 0;
            }

            function report(value) {
              try {
                if (looksVideo(value)) VmoxBridge.report(String(value));
              } catch (error) {}
            }

            function sweep() {
              try {
                var media = document.querySelectorAll('video, source');
                for (var i = 0; i < media.length; i++) {
                  report(media[i].currentSrc || media[i].src || media[i].getAttribute('src'));
                }
                var frames = document.querySelectorAll('iframe');
                for (var j = 0; j < frames.length; j++) {
                  try {
                    if (frames[j].src) VmoxBridge.iframe(frames[j].src);
                  } catch (error) {}
                }
              } catch (error) {}
            }

            if (window.__vmoxHooked) {
              sweep();
              return;
            }
            window.__vmoxHooked = true;

            try {
              var proto = window.HTMLMediaElement && HTMLMediaElement.prototype;
              if (proto) {
                var descriptor = Object.getOwnPropertyDescriptor(proto, 'src');
                if (descriptor && descriptor.set && descriptor.configurable) {
                  Object.defineProperty(proto, 'src', {
                    configurable: true,
                    get: function () {
                      return descriptor.get ? descriptor.get.call(this) : undefined;
                    },
                    set: function (value) {
                      report(value);
                      return descriptor.set.call(this, value);
                    }
                  });
                }
                var originalPlay = proto.play;
                if (originalPlay) {
                  proto.play = function () {
                    var element = this;
                    report(element.currentSrc || element.src);
                    setTimeout(function () {
                      try {
                        report(element.currentSrc || element.src);
                      } catch (error) {}
                    }, 1200);
                    return originalPlay.apply(this, arguments);
                  };
                }
              }
            } catch (error) {}

            try {
              var observer = new MutationObserver(function (records) {
                for (var i = 0; i < records.length; i++) {
                  var added = records[i].addedNodes || [];
                  for (var j = 0; j < added.length; j++) {
                    var node = added[j];
                    if (!node || node.nodeType !== 1) continue;
                    if (node.tagName === 'VIDEO') report(node.currentSrc || node.src);
                    if (node.tagName === 'SOURCE') report(node.src || node.getAttribute('src'));
                    if (node.tagName === 'IFRAME') {
                      try {
                        if (node.src) VmoxBridge.iframe(node.src);
                      } catch (error) {}
                    }
                  }
                }
              });
              var root = document.documentElement || document.body;
              if (root) observer.observe(root, { childList: true, subtree: true });
            } catch (error) {}

            sweep();

            setTimeout(function () {
              try {
                var selectors = ['.vjs-big-play-button', '.jw-icon-display', '.play-button',
                  '.playbtn', '.btn-play', '#play', '.play', '.player__play', '.btn-primary'];
                for (var i = 0; i < selectors.length; i++) {
                  var element = document.querySelector(selectors[i]);
                  if (element) {
                    element.click();
                    return;
                  }
                }
              } catch (error) {}
            }, 900);

            setTimeout(function () {
              try {
                var candidates = document.querySelectorAll('button, a');
                for (var i = 0; i < candidates.length && i < 300; i++) {
                  var text = (candidates[i].textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
                  if (text === 'reproducir' || text === 'ver ahora' || text === 'play' || text === 'ver pelicula') {
                    candidates[i].click();
                    return;
                  }
                }
              } catch (error) {}
            }, 3200);

            setTimeout(function () {
              try {
                sweep();
              } catch (error) {}
            }, 6000);
          } catch (error) {}
        })()
        """
    }
}
