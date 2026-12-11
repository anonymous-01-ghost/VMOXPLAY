package com.appsmarttechnology.vmoxplay

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Rational
import android.view.GestureDetector
import android.view.Gravity
import android.view.ViewGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.media3.ui.PlayerView
import coil.load
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.catalog.HtmlSourceEngine
import com.appsmarttechnology.vmoxplay.data.catalog.M2BoxClient
import com.appsmarttechnology.vmoxplay.data.catalog.Source
import com.appsmarttechnology.vmoxplay.data.catalog.SourceKind
import com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry
import com.appsmarttechnology.vmoxplay.data.DownloadStore
import com.appsmarttechnology.vmoxplay.data.HistoryEntry
import com.appsmarttechnology.vmoxplay.data.HistoryStore
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import com.appsmarttechnology.vmoxplay.ui.TimeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit

/**
 * Pantalla 2: el reproductor.
 *
 * Abre la ficha en un WebView invisible (1x1), intercepta la petición del vídeo
 * real (.mp4 / .m3u8 / .mpd) y lo entrega a ExoPlayer con las cabeceras correctas
 * para evitar el error 403. Además: calidad, velocidad, orientación, PiP e historial.
 */
@UnstableApi
class PlayerActivity : AppCompatActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var playerPage: LinearLayout
    private lateinit var playerContainer: FrameLayout
    private lateinit var playerInfoScroll: View
    private lateinit var txtInfoTitle: TextView
    private lateinit var txtInfoSubtitle: TextView
    private lateinit var txtPlayerMeta: TextView
    private lateinit var txtPlayerGenres: TextView
    private lateinit var txtPlayerOverview: TextView
    private lateinit var relatedSection: View
    private lateinit var relatedProgress: View
    private lateinit var relatedContainer: LinearLayout
    private lateinit var txtRelatedTitle: TextView
    private lateinit var webView: WebView
    private lateinit var loadingPanel: LinearLayout
    private lateinit var errorPanel: LinearLayout
    private lateinit var txtLoadingDetail: TextView
    private lateinit var txtError: TextView
    private lateinit var txtNotice: TextView
    private lateinit var playerTools: View
    private lateinit var playerTopBar: View
    private lateinit var txtPlayerTitle: TextView
    private lateinit var txtPlayerSubtitle: TextView
    private lateinit var btnPlayerBack: TextView
    private lateinit var btnQuality: TextView
    private lateinit var btnSpeed: TextView
    private lateinit var btnAudio: TextView
    private lateinit var btnSubs: TextView
    private lateinit var btnFullscreen: TextView
    private lateinit var btnDownload: TextView
    private lateinit var btnPip: TextView
    private lateinit var historyStore: HistoryStore

    private val handler = Handler(Looper.getMainLooper())

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private var pageUrl: String = ""
    private var providedPlayerUrl: String? = null
    private var sourceId: String? = null
    /** Pluto y similares: se muestra la página y se usa su propio reproductor. */
    @Volatile
    private var webPlayerMode = false
    /** Solo en películas: en series se navega la ficha y se elige episodio. */
    @Volatile
    private var capturePlutoMedia = false
    private var animeSource: Source? = null
    private var animeEpisodes: List<Pair<String, String>> = emptyList()
    private var animeIndex = 0
    private var animeAttempts = 0
    private var skipEpisodePicker = false
    private var plutoSeasonIndex = 0
    private var plutoDialogShown = false
    private var plutoAllowSeasons = true
    private var historyKey: String = ""
    private var pageTitle: String = ""
    private var subtitle: String = ""
    private var posterUrl: String = ""
    private var lastLoadedUrl: String? = null
    private var videoFound = false
    private var iframeHops = 0
    private var probeAttempts = 0
    private var resumeOnStart = false
    private var pendingResumeMs: Long = 0L
    private var resumeDialog: AlertDialog? = null
    private var videoHeights: List<Int> = emptyList()
    private var textTracks: List<TextTrack> = emptyList()
    private var audioTracks: List<AudioTrack> = emptyList()
    private var selectedSubtitle = SUBTITLES_OFF
    private var speed: Float = 1f
    private var isFullscreen = false
    private var currentVideoUrl: String? = null
    private var currentVideoHeaders: Map<String, String> = emptyMap()
    /** Cabeceras reales que el WebView iba a enviar al pedir el vídeo (clave para evitar el 403). */
    @Volatile
    private var capturedVideoHeaders: Map<String, String> = emptyMap()
    /** Si las cabeceras capturadas vienen de un GET real (y no de un preflight). */
    @Volatile
    private var capturedFromGet = false
    private var playbackAttempt = 0
    private var lastPlayedVideoUrl: String? = null
    /** Cabeceras elegidas tras probar variantes contra el CDN (si alguna responde 2xx). */
    private var chosenHeaders: Map<String, String>? = null
    private var orientationBeforePip = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    // Siguiente episodio (autoplay)
    private var nextPlayerUrl: String? = null
    private var nextKey: String? = null
    private var nextLabel: String = ""
    private var nextPoster: String = ""
    private var nextCountdown = 0

    @UnstableApi
    private data class TextTrack(
        val label: String,
        val group: Tracks.Group,
        val trackIndex: Int
    )

    @UnstableApi
    private data class AudioTrack(
        val label: String,
        val group: Tracks.Group,
        val trackIndex: Int
    )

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

    private val saveRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            saveProgress()
            handler.postDelayed(this, SAVE_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pageUrl = intent.getStringExtra(EXTRA_PAGE_URL).orEmpty()
        providedPlayerUrl = intent.getStringExtra(EXTRA_PLAYER_URL)?.takeIf { it.isNotBlank() }
        sourceId = intent.getStringExtra(EXTRA_SOURCE_ID)?.takeIf { it.isNotBlank() }
        skipEpisodePicker = intent.getBooleanExtra("skipEpisodePicker", false)
        if (pageUrl.isBlank()) {
            finish()
            return
        }
        historyKey = intent.getStringExtra(EXTRA_HISTORY_KEY)?.takeIf { it.isNotBlank() } ?: pageUrl
        pageTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
        posterUrl = intent.getStringExtra(EXTRA_POSTER).orEmpty()
        nextPlayerUrl = intent.getStringExtra(EXTRA_NEXT_URL)?.takeIf { it.isNotBlank() }
        nextKey = intent.getStringExtra(EXTRA_NEXT_KEY)?.takeIf { it.isNotBlank() }
        nextLabel = intent.getStringExtra(EXTRA_NEXT_LABEL).orEmpty()
        nextPoster = intent.getStringExtra(EXTRA_NEXT_POSTER).orEmpty()

        setContentView(R.layout.activity_player)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isFullscreen) {
                    toggleFullscreen()
                } else {
                    finish()
                }
            }
        })
        playerPage = findViewById(R.id.playerPage)
        playerView = findViewById(R.id.playerView)
        playerContainer = findViewById(R.id.playerContainer)
        playerInfoScroll = findViewById(R.id.playerInfoScroll)
        txtInfoTitle = findViewById(R.id.txtInfoTitle)
        txtInfoSubtitle = findViewById(R.id.txtInfoSubtitle)
        txtPlayerMeta = findViewById(R.id.txtPlayerMeta)
        txtPlayerGenres = findViewById(R.id.txtPlayerGenres)
        txtPlayerOverview = findViewById(R.id.txtPlayerOverview)
        relatedSection = findViewById(R.id.relatedSection)
        relatedProgress = findViewById(R.id.relatedProgress)
        relatedContainer = findViewById(R.id.relatedContainer)
        txtRelatedTitle = findViewById(R.id.txtRelatedTitle)
        webView = findViewById(R.id.hiddenWebView)
        loadingPanel = findViewById(R.id.loadingPanel)
        errorPanel = findViewById(R.id.errorPanel)
        txtLoadingDetail = findViewById(R.id.txtLoadingDetail)
        txtError = findViewById(R.id.txtError)
        txtNotice = findViewById(R.id.txtNotice)
        playerTools = findViewById(R.id.playerTools)
        playerTopBar = findViewById(R.id.playerTopBar)
        txtPlayerTitle = findViewById(R.id.txtPlayerTitle)
        txtPlayerSubtitle = findViewById(R.id.txtPlayerSubtitle)
        btnPlayerBack = findViewById(R.id.btnPlayerBack)
        btnQuality = findViewById(R.id.btnQuality)
        btnSpeed = findViewById(R.id.btnSpeed)
        btnAudio = findViewById(R.id.btnAudio)
        btnSubs = findViewById(R.id.btnSubs)
        btnFullscreen = findViewById(R.id.btnFullscreen)
        btnDownload = findViewById(R.id.btnDownload)
        btnPip = findViewById(R.id.btnPip)

        txtPlayerTitle.text = pageTitle.ifBlank { "VMOX PLAY" }
        txtPlayerSubtitle.visibility = View.GONE
        txtInfoTitle.text = pageTitle.ifBlank { "VMOX PLAY" }
        txtInfoSubtitle.text = subtitle.ifBlank { "Reproducción en VMOX PLAY" }
        btnPlayerBack.setOnClickListener { if (isFullscreen) toggleFullscreen() else finish() }

        historyStore = HistoryStore(this)
        speed = prefs().getFloat(KEY_SPEED, 1f)

        txtLoadingDetail.text = when {
            subtitle.isNotBlank() -> "«${pageTitle}» · $subtitle"
            pageTitle.isNotBlank() -> "Abriendo: $pageTitle"
            else -> "Abriendo la ficha…"
        }

        findViewById<Button>(R.id.btnRetry).setOnClickListener { startFishing(reload = true) }
        findViewById<Button>(R.id.btnBrowser).setOnClickListener { openInBrowser() }
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }

        setupTools()
        loadPlayerContent()
        offerResumeIfNeeded()

        WindowCompat.setDecorFitsSystemWindows(window, true)
        applyPlayerSystemInsets()
        showSystemBars()
        setupPlayer()
        setupWebView()
        startFishing(reload = false)
    }

    /**
     * El sistema aplica edge-to-edge en versiones recientes de Android.
     * Reservamos explícitamente el espacio de la barra de estado para que el
     * reproductor comience debajo de ella y no quede detrás de los iconos.
     */
    private fun applyPlayerSystemInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(playerPage) { view, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val sideInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                sideInsets.left,
                topInset,
                sideInsets.right,
                sideInsets.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(playerPage)
    }

    // ---------------------------------------------------------------- Herramientas

    private fun setupTools() {
        btnSpeed.text = speedLabel(speed)
        installControllerActions()
        installPipButton()
        txtNotice.setOnClickListener { cancelNextEpisode() }
        setupSkipGestures()
    }

    private fun installControllerActions() {
        val settingsId = resources.getIdentifier("exo_settings", "id", packageName)
            .takeIf { it != 0 }
            ?: resources.getIdentifier("exo_settings", "id", "androidx.media3.ui")

        val settingsButton = if (settingsId != 0) {
            playerView.findViewById<View>(settingsId)
        } else {
            null
        }

        // El engranaje abre Calidad, Audio y Velocidad.
        settingsButton?.setOnClickListener { showSettingsMenu(it) }

        val downloadParent = btnDownload.parent as? ViewGroup
        downloadParent?.removeView(btnDownload)
        btnDownload.text = "↓"
        btnDownload.textSize = 22f
        btnDownload.gravity = Gravity.CENTER
        btnDownload.contentDescription = "Descargar"
        btnDownload.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        btnDownload.isClickable = true
        btnDownload.isFocusable = true
        btnDownload.setBackgroundResource(android.R.drawable.list_selector_background)
        btnDownload.setOnClickListener { downloadCurrent() }

        val parent = settingsButton?.parent as? ViewGroup
        if (parent != null) {
            val settingsIndex = parent.indexOfChild(settingsButton).coerceAtLeast(0)
            val params = settingsButton.layoutParams?.let { ViewGroup.LayoutParams(it) }
                ?: ViewGroup.LayoutParams(dp(48), dp(48))
            parent.addView(btnDownload, settingsIndex, params)

            fun controllerButton(label: String, description: String, onClick: (View) -> Unit) =
                TextView(this).apply {
                    text = label
                    textSize = if (label == "CC") 14f else 23f
                    gravity = Gravity.CENTER
                    setTextColor(ContextCompat.getColor(this@PlayerActivity, R.color.text_primary))
                    contentDescription = description
                    isClickable = true
                    isFocusable = true
                    setBackgroundResource(android.R.drawable.list_selector_background)
                    setOnClickListener(onClick)
                    layoutParams = ViewGroup.LayoutParams(dp(48), dp(48))
                }

            val subtitlesButton = controllerButton("CC", "Subtítulos") {
                showSubtitleMenu(it)
            }
            val fullscreenButton = controllerButton("⛶", "Pantalla completa") {
                toggleFullscreen()
            }
            val downloadIndex = parent.indexOfChild(btnDownload).coerceAtLeast(0)
            parent.addView(subtitlesButton, downloadIndex)
            parent.addView(fullscreenButton, downloadIndex + 1)
            btnSubs = subtitlesButton
            btnFullscreen = fullscreenButton
        } else {
            // Si Media3 no expone el engranaje, mantener Descargar sobre el vídeo.
            val params = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(12)
                bottomMargin = dp(54)
            }
            playerContainer.addView(btnDownload, params)
        }
    }

    private fun installPipButton() {
        val supported = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        btnPip.text = "▣"
        btnPip.textSize = 20f
        btnPip.gravity = Gravity.CENTER
        btnPip.contentDescription = "Ventana flotante"
        btnPip.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        btnPip.setBackgroundResource(android.R.drawable.list_selector_background)
        btnPip.isClickable = true
        btnPip.isFocusable = true
        btnPip.setOnClickListener { enterPip() }
        btnPip.isVisible = supported
        // El botón permanece en el encabezado, ocupando el antiguo espacio de VMOX.
    }

    private fun showSettingsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(Menu.NONE, 1, 0, "Calidad")
        popup.menu.add(Menu.NONE, 2, 1, "Audio")
        popup.menu.add(Menu.NONE, 3, 2, "Velocidad")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> showQualityMenu(anchor)
                2 -> showAudioMenu(anchor)
                3 -> showSpeedMenu(anchor)
            }
            true
        }
        popup.show()
    }

    private fun loadPlayerContent() {
        txtInfoTitle.text = pageTitle.ifBlank { "VMOX PLAY" }
        txtInfoSubtitle.text = subtitle.ifBlank { "Disponible en VMOX PLAY" }

        val supportedCatalogPage = pageUrl.contains("/pelicula/") ||
            pageUrl.contains("/serie/")
        if (!supportedCatalogPage) {
            relatedSection.isVisible = false
            return
        }

        relatedSection.isVisible = true
        relatedProgress.isVisible = true
        txtRelatedTitle.text = if (pageUrl.contains("/serie/")) "Series similares" else "Películas similares"

        lifecycleScope.launch {
            val details = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.details(pageUrl) }.getOrNull()
            }
            if (isFinishing || isDestroyed) return@launch

            if (details == null) {
                relatedProgress.isVisible = false
                relatedSection.isVisible = false
                return@launch
            }

            txtInfoTitle.text = details.title
            val metadata = listOfNotNull(
                details.year,
                details.runtimeMinutes?.let { "$it min" },
                details.rating?.let { "★ $it" },
                if (details.isSeries) "Serie" else "Película"
            ).joinToString(" · ")
            txtPlayerMeta.text = metadata
            txtPlayerGenres.text = details.genres.joinToString(" · ")
            txtPlayerGenres.isVisible = details.genres.isNotEmpty()
            txtPlayerOverview.text = details.overview.orEmpty()
            txtPlayerOverview.isVisible = !details.overview.isNullOrBlank()

            val kind = if (details.isSeries) "serie" else "movie"
            val candidates = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.list(kind, 1).items }
                    .getOrDefault(emptyList())
                    .filterNot { it.pageUrl.trimEnd('/') == details.key.trimEnd('/') }
                    .distinctBy { it.pageUrl }
                    .take(10)
            }

            val related = coroutineScope {
                candidates.map { candidate ->
                    async(Dispatchers.IO) {
                        val candidateDetails = runCatching {
                            CatalogApi.details(candidate.pageUrl)
                        }.getOrNull() ?: return@async null

                        val overlap = candidateDetails.genres.count { candidateGenre ->
                            details.genres.any { currentGenre ->
                                currentGenre.equals(candidateGenre, ignoreCase = true)
                            }
                        }
                        if (overlap > 0) candidate to overlap else null
                    }
                }.awaitAll().filterNotNull()
            }.sortedByDescending { it.second }.map { it.first }.take(10)

            if (isFinishing || isDestroyed) return@launch
            renderRelatedTitles(related)
            relatedProgress.isVisible = false
            relatedSection.isVisible = related.isNotEmpty()
        }
    }

    private fun renderRelatedTitles(items: List<SearchResult>) {
        relatedContainer.removeAllViews()
        items.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    dp(112),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(12)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { openRelatedTitle(item) }
            }

            val poster = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(160)
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = ContextCompat.getDrawable(this@PlayerActivity, R.drawable.bg_poster)
                clipToOutline = true
                load(item.posterUrl) {
                    placeholder(R.color.panel_high)
                    error(R.color.panel_high)
                    crossfade(true)
                }
                contentDescription = item.title
            }

            val title = TextView(this).apply {
                text = item.title
                setTextColor(ContextCompat.getColor(this@PlayerActivity, R.color.text_primary))
                textSize = 11f
                maxLines = 2
                gravity = Gravity.START
                setPadding(0, dp(7), dp(2), 0)
            }

            card.addView(poster)
            card.addView(title)
            relatedContainer.addView(card)
        }
    }

    private fun openRelatedTitle(item: SearchResult) {
        val intent = Intent(this, DetailActivity::class.java)
            .putExtra(DetailActivity.EXTRA_PAGE_URL, item.pageUrl)
            .putExtra(DetailActivity.EXTRA_TITLE, item.title)
            .putExtra(DetailActivity.EXTRA_POSTER, item.posterUrl.orEmpty())
        startActivity(intent)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    /** Doble toque en el centro: retrocede o avanza diez segundos. */
    private fun setupSkipGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!videoFound || !::player.isInitialized) return false
                if (e.y < playerView.height * 0.18f || e.y > playerView.height * 0.82f) {
                    return false
                }
                if (e.x < playerView.width / 2f) {
                    player.seekBack()
                    showNotice("−10 segundos")
                } else {
                    player.seekForward()
                    showNotice("+10 segundos")
                }
                return true
            }
        })
        // No consumimos el toque: PlayerView conserva su gesto normal para mostrar controles.
        playerView.setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            false
        }
    }

    private fun showQualityMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val group = 1
        popup.menu.add(group, 0, 0, "Automática")
        videoHeights.forEachIndexed { index, height ->
            popup.menu.add(group, height, index + 1, "${height}p")
        }
        popup.setOnMenuItemClickListener { item ->
            applyQuality(if (item.itemId == 0) null else item.itemId)
            true
        }
        popup.show()
    }

    private fun applyQuality(height: Int?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (height == null) {
            builder.setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
            builder.setMinVideoSize(0, 0)
            btnQuality.text = getString(R.string.quality_auto)
            showNotice("Calidad automática")
        } else {
            builder.setMaxVideoSize(Int.MAX_VALUE, height)
            builder.setMinVideoSize(1, height)
            btnQuality.text = getString(R.string.quality_format, height)
            showNotice("Calidad: ${height}p")
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun showSpeedMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        SPEEDS.forEachIndexed { index, value ->
            popup.menu.add(Menu.NONE, (value * 100).toInt(), index, speedLabel(value))
        }
        popup.setOnMenuItemClickListener { item ->
            applySpeed(item.itemId / 100f)
            true
        }
        popup.show()
    }

    private fun applySpeed(value: Float) {
        speed = value
        if (::player.isInitialized) player.setPlaybackSpeed(value)
        btnSpeed.text = speedLabel(value)
        prefs().edit().putFloat(KEY_SPEED, value).apply()
        showNotice("Velocidad: ${speedLabel(value)}")
    }

    private fun speedLabel(value: Float): String =
        if (value == value.toInt().toFloat()) "${value.toInt()}x" else "${value}x"

    // ---------------------------------------------------------------- Pantalla completa

    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        val containerParams = playerContainer.layoutParams
        if (isFullscreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            // En fullscreen el encabezado es una superposición temporal del vídeo,
            // no ocupa altura ni reduce el área de reproducción.
            (playerTopBar.parent as? ViewGroup)?.removeView(playerTopBar)
            playerContainer.addView(
                playerTopBar,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(64),
                    Gravity.TOP
                )
            )
            playerTopBar.visibility = View.GONE
            containerParams.height = 0
            if (containerParams is android.widget.LinearLayout.LayoutParams) {
                containerParams.weight = 1f
            }
            playerInfoScroll.visibility = View.GONE
            btnFullscreen.text = "⤡"
            enterImmersiveMode()
            playerView.showController()
            showNotice("Pantalla completa horizontal")
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            (playerTopBar.parent as? ViewGroup)?.removeView(playerTopBar)
            playerPage.addView(
                playerTopBar,
                0,
                android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(64)
                ).apply { bottomMargin = dp(10) }
            )
            playerTopBar.visibility = View.VISIBLE
            containerParams.height = dp(220)
            if (containerParams is android.widget.LinearLayout.LayoutParams) {
                containerParams.weight = 0f
            }
            playerInfoScroll.visibility = View.VISIBLE
            btnFullscreen.text = "⛶"
            WindowCompat.setDecorFitsSystemWindows(window, true)
            showSystemBars()
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            showNotice("Volviste al reproductor")
        }
        playerContainer.layoutParams = containerParams
    }

    private fun showSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // ---------------------------------------------------------------- Subtítulos

    private fun showSubtitleMenu(anchor: View) {
        if (textTracks.isEmpty()) {
            showNotice("Este vídeo no tiene subtítulos")
            return
        }
        val popup = PopupMenu(this, anchor)
        popup.menu.add(SUBTITLE_GROUP, SUBTITLES_OFF, 0, "Desactivados")
        textTracks.forEachIndexed { index, track ->
            popup.menu.add(SUBTITLE_GROUP, index + 1, index + 1, track.label)
        }
        popup.setOnMenuItemClickListener { item ->
            val track = if (item.itemId == SUBTITLES_OFF) null else textTracks.getOrNull(item.itemId - 1)
            applySubtitle(track)
            true
        }
        popup.show()
    }

    private fun showAudioMenu(anchor: View) {
        if (audioTracks.isEmpty()) {
            showNotice("Este vídeo no ofrece pistas de audio alternativas")
            return
        }
        val popup = PopupMenu(this, anchor)
        popup.menu.add(AUDIO_GROUP, AUDIO_AUTO, 0, "Automático")
        audioTracks.forEachIndexed { index, track ->
            popup.menu.add(AUDIO_GROUP, index + 1, index + 1, track.label)
        }
        popup.setOnMenuItemClickListener { item ->
            val track = if (item.itemId == AUDIO_AUTO) null else audioTracks.getOrNull(item.itemId - 1)
            applyAudio(track)
            true
        }
        popup.show()
    }

    private fun applyAudio(track: AudioTrack?) {
        val builder = player.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
        if (track != null) {
            builder.addOverride(TrackSelectionOverride(track.group.mediaTrackGroup, track.trackIndex))
            showNotice("Audio: ${track.label}")
        } else {
            showNotice("Audio automático")
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun applySubtitle(track: TextTrack?) {
        val builder = player.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (track == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            selectedSubtitle = SUBTITLES_OFF
            showNotice("Subtítulos desactivados")
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.addOverride(TrackSelectionOverride(track.group.mediaTrackGroup, track.trackIndex))
            selectedSubtitle = textTracks.indexOf(track) + 1
            showNotice("Subtítulos: ${track.label}")
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun updateTextTracks(tracks: Tracks) {
        val list = ArrayList<TextTrack>()
        tracks.groups.forEach { group ->
            if (group.type != C.TRACK_TYPE_TEXT) return@forEach
            for (index in 0 until group.length) {
                val format = group.getTrackFormat(index)
                val label = format.label?.takeIf { it.isNotBlank() }
                    ?: format.language?.takeIf { it.isNotBlank() }
                    ?: "Subtítulo ${list.size + 1}"
                list += TextTrack(label, group, index)
            }
        }
        textTracks = list
    }

    private fun updateAudioTracks(tracks: Tracks) {
        val list = ArrayList<AudioTrack>()
        tracks.groups.forEach { group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEach
            for (index in 0 until group.length) {
                val format = group.getTrackFormat(index)
                val language = format.language?.takeIf { it.isNotBlank() && it != "und" }
                val label = format.label?.takeIf { it.isNotBlank() }
                    ?: language?.uppercase()
                    ?: "Audio ${list.size + 1}"
                list += AudioTrack(label, group, index)
            }
        }
        audioTracks = list
    }

    // ---------------------------------------------------------------- Siguiente episodio

    private val nextRunnable = object : Runnable {
        override fun run() {
            if (nextCountdown <= 0) {
                startNextEpisode()
                return
            }
            showNotice("Siguiente: $nextLabel en ${nextCountdown}s · toca para cancelar")
            nextCountdown -= 1
            handler.postDelayed(this, 1_000)
        }
    }

    private fun maybeAutoplayNext() {
        if (nextPlayerUrl == null || nextCountdown > 0) return
        nextCountdown = 5
        handler.post(nextRunnable)
    }

    private fun cancelNextEpisode() {
        if (nextCountdown <= 0) return
        nextCountdown = 0
        handler.removeCallbacks(nextRunnable)
        showNotice("Reproducción automática cancelada")
    }

    private fun startNextEpisode() {
        val url = nextPlayerUrl ?: return
        nextCountdown = 0
        saveProgress()
        val intent = Intent(this, PlayerActivity::class.java)
            .putExtra(EXTRA_PAGE_URL, pageUrl)
            .putExtra(EXTRA_PLAYER_URL, url)
            .putExtra(EXTRA_HISTORY_KEY, nextKey ?: url)
            .putExtra(EXTRA_TITLE, pageTitle)
            .putExtra(EXTRA_SUBTITLE, nextLabel)
            .putExtra(EXTRA_POSTER, nextPoster)
        startActivity(intent)
        finish()
    }

    private fun downloadCurrent() {
        val url = currentVideoUrl
        if (url.isNullOrBlank()) {
            showNotice("El vídeo todavía se está preparando")
            return
        }
        showNotice("Preparando descarga…")
        lifecycleScope.launch {
            // Se descarga solo la variante de menor peso para que quepa y tarde menos.
            val offlineUrl = withContext(Dispatchers.IO) {
                runCatching { resolveOfflineVariant(url, currentVideoHeaders) }.getOrDefault(url)
            }
            val id = DownloadStore.start(
                context = this@PlayerActivity,
                url = offlineUrl,
                title = pageTitle.ifBlank { "Sin título" },
                subtitle = subtitle,
                poster = posterUrl,
                pageUrl = pageUrl,
                historyKey = historyKey,
                headers = currentVideoHeaders
            )
            if (id != null) {
                showNotice("Descargando para ver sin conexión")
                Toast.makeText(this@PlayerActivity, "Añadido a Descargas", Toast.LENGTH_SHORT).show()
            } else {
                showNotice("No se pudo iniciar la descarga")
            }
        }
    }

    /** Del `master.m3u8` elige la variante de menor bitrate y devuelve su playlist. */
    private fun resolveOfflineVariant(masterUrl: String, headers: Map<String, String>): String {
        if (!masterUrl.contains(".m3u8", ignoreCase = true)) return masterUrl
        val request = Request.Builder().url(masterUrl).apply {
            headers.forEach { (key, value) -> header(key, value) }
        }.build()
        val text = httpClient.newCall(request).execute().use { it.body?.string().orEmpty() }
        if (!text.contains("#EXT-X-STREAM-INF")) return masterUrl

        var chosen: String? = null
        var chosenBandwidth = Int.MAX_VALUE
        val lines = text.lines()
        for (index in lines.indices) {
            val line = lines[index].trim()
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue
            val bandwidth = Regex("""BANDWIDTH=(\d+)""")
                .find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
            val uri = lines.getOrNull(index + 1)?.trim()
                ?.takeIf { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            if (bandwidth < chosenBandwidth) {
                chosenBandwidth = bandwidth
                chosen = uri
            }
        }
        val variant = chosen ?: return masterUrl
        return masterUrl.toHttpUrlOrNull()?.resolve(variant)?.toString() ?: masterUrl
    }

    private fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            Toast.makeText(this, "Este dispositivo no admite ventana flotante.", Toast.LENGTH_SHORT)
                .show()
            return
        }
        if (!videoFound) {
            Toast.makeText(this, "El vídeo todavía se está preparando.", Toast.LENGTH_SHORT).show()
            return
        }
        enterPipSafely()
    }

    /**
     * PiP exige una actividad redimensionable: si el usuario fijó una orientación,
     * hay que soltarla antes de entrar en ventana flotante.
     */
    private fun enterPipSafely() {
        resumeDialog?.dismiss()
        resumeDialog = null
        val attempt = {
            runCatching { enterPictureInPictureMode(pipParams()) }.getOrDefault(false)
        }
        if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            orientationBeforePip = requestedOrientation
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            handler.postDelayed({
                Log.d(TAG, "PiP solicitado (tras soltar orientación)")
                attempt()
            }, 300)
        } else {
            Log.d(TAG, "PiP solicitado")
            attempt()
        }
    }

    private fun pipParams(): PictureInPictureParams =
        PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        Log.d(TAG, "onUserLeaveHint videoFound=$videoFound playing=${::player.isInitialized && player.isPlaying}")
        if (videoFound && ::player.isInitialized && player.playWhenReady &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            enterPipSafely()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            playerTopBar.visibility = View.GONE
            playerInfoScroll.visibility = View.GONE
            playerContainer.layoutParams = playerContainer.layoutParams.apply {
                height = ViewGroup.LayoutParams.MATCH_PARENT
            }
        } else if (videoFound) {
            playerTopBar.visibility = View.VISIBLE
            playerInfoScroll.visibility = if (isFullscreen) View.GONE else View.VISIBLE
            playerContainer.layoutParams = playerContainer.layoutParams.apply {
                height = if (isFullscreen) ViewGroup.LayoutParams.MATCH_PARENT else dp(220)
            }
            playerView.showController()
            requestedOrientation = if (isFullscreen) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            orientationBeforePip = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun showNotice(message: String) {
        txtNotice.text = message
        txtNotice.visibility = View.VISIBLE
        handler.removeCallbacks(noticeRunnable)
        handler.postDelayed(noticeRunnable, NOTICE_MS)
    }

    private val noticeRunnable = Runnable { txtNotice.visibility = View.GONE }

    // ---------------------------------------------------------------- Historial

    private fun offerResumeIfNeeded() {
        val entry = historyStore.find(historyKey) ?: return
        if (!entry.hasProgress) return
        pendingResumeMs = entry.positionMs
        resumeDialog = AlertDialog.Builder(this)
            .setTitle("Continuar viendo")
            .setMessage(
                "Te quedaste en ${TimeText.format(entry.positionMs)} de " +
                    (entry.subtitle?.takeIf { it.isNotBlank() } ?: entry.title) + "."
            )
            .setPositiveButton("Reanudar") { _, _ -> pendingResumeMs = entry.positionMs }
            .setNegativeButton("Empezar de nuevo") { _, _ -> pendingResumeMs = 0 }
            .setOnDismissListener { resumeDialog = null }
            .show()
    }

    private fun saveProgress() {
        if (!videoFound || !::player.isInitialized) return
        val duration = player.duration
        if (duration <= 0) return
        val position = player.currentPosition.coerceAtLeast(0)
        historyStore.save(
            HistoryEntry(
                key = historyKey,
                title = pageTitle.ifBlank { "Sin título" },
                subtitle = subtitle.takeIf { it.isNotBlank() },
                posterUrl = posterUrl.takeIf { it.isNotBlank() },
                pageUrl = pageUrl,
                playerUrl = providedPlayerUrl,
                positionMs = position,
                durationMs = duration,
                kind = if (pageUrl.contains("/serie/") || historyKey.contains("/serie/")) "serie" else "movie",
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    // ---------------------------------------------------------------- Reproductor

    private fun setupPlayer() {
        player = ExoPlayer.Builder(this).build().also { exoPlayer ->
            exoPlayer.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (isFinishing) return
                    Log.w(TAG, "Error de reproducción: ${error.errorCodeName}", error)
                    val httpCode = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
                        ?.responseCode
                    val videoUrl = lastPlayedVideoUrl
                    // Muchos CDN rechazan al reproductor nativo si no repite el Referer/Origin
                    // exactos del navegador. Si falla con 403, se reintenta con el Referer del sitio.
                    if (httpCode == 403 && playbackAttempt == 0 && videoUrl != null) {
                        playbackAttempt = 1
                        Log.w(TAG, "403 con cabeceras del navegador; reintentando con Referer del sitio")
                        playNative(videoUrl, fallbackToSiteReferer = true)
                        return
                    }
                    val detail = if (httpCode != null) " · HTTP $httpCode" else ""
                    fail("No se pudo reproducir esta fuente (${error.errorCodeName}$detail).\n\nPrueba a recargar la ficha o abre la página en el navegador.")
                }

                override fun onTracksChanged(tracks: Tracks) {
                    updateVideoHeights(tracks)
                    updateTextTracks(tracks)
                    updateAudioTracks(tracks)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    // En cuanto hay vídeo listo se quita el panel de búsqueda, sea cual
                    // sea la fuente (P1, v3, LAT/TIO, Pluto o M2).
                    if (playbackState == Player.STATE_READY) {
                        loadingPanel.visibility = View.GONE
                        errorPanel.visibility = View.GONE
                    }
                    if (playbackState == Player.STATE_ENDED) maybeAutoplayNext()
                }

                override fun onRenderedFirstFrame() {
                    loadingPanel.visibility = View.GONE
                    errorPanel.visibility = View.GONE
                }
            })
        }
        playerView.player = player
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility: Int ->
            if (isFullscreen) {
                playerTopBar.visibility = if (visibility == View.VISIBLE) View.VISIBLE else View.GONE
            }
        })
        player.setPlaybackSpeed(speed)
        player.setSeekBackIncrementMs(SKIP_INTERVAL_MS)
        player.setSeekForwardIncrementMs(SKIP_INTERVAL_MS)
    }

    private fun updateVideoHeights(tracks: Tracks) {
        val heights = LinkedHashSet<Int>()
        tracks.groups.forEach { group ->
            if (group.type != C.TRACK_TYPE_VIDEO) return@forEach
            for (index in 0 until group.length) {
                val height = group.getTrackFormat(index).height
                if (height > 0) heights.add(height)
            }
        }
        videoHeights = heights.sortedDescending()
    }

    /**
     * Reproduce la URL pescada.
     *
     * Lo importante es repetir las cabeceras que el WebView habría enviado: muchos CDN
     * (sobre todo los que usan tokens `pg`/`pt`) devuelven 403 si cambia el User-Agent,
     * el Referer, el Origin o faltan las `sec-fetch-*`.
     */
    private fun playNative(videoUrl: String, fallbackToSiteReferer: Boolean = false) {
        lastPlayedVideoUrl = videoUrl
        val pageReferer = SourceConfig.refererFor(webView.url ?: lastLoadedUrl ?: pageUrl)
        val headers = LinkedHashMap<String, String>()

        val winning = chosenHeaders
        if (winning != null && !fallbackToSiteReferer) {
            // Combinación que el CDN aceptó en la prueba previa: se usa tal cual.
            headers.putAll(winning)
        } else {
            // 1) Cabeceras reales del navegador (las captura shouldInterceptRequest).
            capturedVideoHeaders.forEach { (key, value) ->
                val lower = key.lowercase()
                if (lower == "host" || lower == "connection" || lower == "range" ||
                    lower == "accept-encoding" || lower == "content-length" || lower == "cookie"
                ) {
                    return@forEach
                }
                headers[key] = value
            }

            // 2) Valores imprescindibles si el navegador no los mandó.
            if (headers.keys.none { it.equals("User-Agent", true) }) {
                headers["User-Agent"] = webView.settings.userAgentString
            }
            if (fallbackToSiteReferer) {
                // Variante 2: Referer completo del documento y sin Origin.
                headers["Referer"] = webView.url ?: pageReferer
                headers.keys.filter { it.equals("Origin", true) }.forEach { headers.remove(it) }
            } else {
                if (headers.keys.none { it.equals("Referer", true) }) {
                    headers["Referer"] = pageReferer
                }
                if (headers.keys.none { it.equals("Origin", true) }) {
                    headers["Origin"] = pageReferer.removeSuffix("/")
                }
            }
            if (headers.keys.none { it.equals("Accept", true) }) {
                headers["Accept"] = "*/*"
            }
            val cookie = runCatching { CookieManager.getInstance().getCookie(videoUrl) }.getOrNull()
            if (!cookie.isNullOrBlank()) headers["Cookie"] = cookie
        }

        val userAgent = headers["User-Agent"] ?: SourceConfig.USER_AGENT
        Log.d(TAG, "Cabeceras de reproducción: ${headers.keys} (ganadora=${winning != null}, fallback=$fallbackToSiteReferer)")

        val upstreamFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        // La caché permite reproducir sin conexión lo que ya se ha descargado.
        val dataSourceFactory = DownloadStore.playbackDataSourceFactory(this, upstreamFactory)
        currentVideoUrl = videoUrl
        currentVideoHeaders = headers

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
        player.setPlaybackSpeed(speed)
        player.playWhenReady = true
        playerTopBar.visibility = View.VISIBLE
        playerView.showController()

        if (pendingResumeMs > 0) {
            player.seekTo(pendingResumeMs)
            showNotice("Reanudando desde ${TimeText.format(pendingResumeMs)}")
            pendingResumeMs = 0
        }

        handler.removeCallbacks(saveRunnable)
        handler.postDelayed(saveRunnable, SAVE_INTERVAL_MS)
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
        val debuggable =
            (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) WebView.setWebContentsDebuggingEnabled(true)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                Log.d(TAG, "CONSOLE: ${consoleMessage.message()}")
                return true
            }

            /** Pluto abre su player en una ventana nueva: se carga en el mismo WebView. */
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                if (!webPlayerMode) return false
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val popup = WebView(this@PlayerActivity)
                popup.settings.javaScriptEnabled = true
                popup.settings.domStorageEnabled = true
                popup.settings.mediaPlaybackRequiresUserGesture = false
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        popupView: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val target = request?.url?.toString() ?: return true
                        Log.d(TAG, "POPUP -> $target")
                        loadPage(target, referer = pageUrl)
                        return true
                    }
                }
                transport.webView = popup
                resultMsg?.sendToTarget()
                return true
            }
        }

        webView.webViewClient = object : WebViewClient() {

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                // Modo Pluto: se dejan pasar los medios (su player los necesita) pero se
                // captura la URL firmada para reproducirla con ExoPlayer en vez de la web.
                if (webPlayerMode) {
                    val mediaHost = request.url.host?.lowercase().orEmpty()
                    val adHost = mediaHost.contains("doubleclick") ||
                        mediaHost.contains("googlesyndication") ||
                        mediaHost.contains("google-analytics") ||
                        mediaHost.contains("googletagmanager") ||
                        mediaHost.contains("scorecardresearch") ||
                        mediaHost.contains("tealium") ||
                        mediaHost.contains("adsystem")
                    if (adHost) {
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    val mediaUrl = request.url.toString()
                    val plutoMedia = mediaUrl.contains("pluto.tv")
                    val isOnDemand = !plutoMedia || mediaUrl.contains("/episode/") || mediaUrl.contains(".mp4")
                    val isAuxAudio = mediaUrl.contains("/audio/")
                    if (capturePlutoMedia && !request.isForMainFrame && isVideoUrl(mediaUrl) &&
                        isOnDemand && !isAuxAudio &&
                        !request.method.equals("OPTIONS", ignoreCase = true)
                    ) {
                        capturedVideoHeaders = HashMap(request.requestHeaders)
                        capturedFromGet = request.method.equals("GET", ignoreCase = true)
                        Log.d(TAG, "MEDIA Pluto (${request.method}): $mediaUrl")
                        runOnUiThread { onVideoDetected(mediaUrl) }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                val url = request.url.toString()

                // El player rechaza peticiones sin Referer de la web y WebView no deja
                // fijar esa cabecera: se descarga con OkHttp y se le sirve el HTML.
                if (request.isForMainFrame && url.contains("player.pelisplustv.online")) {
                    proxyDocument(url)?.let { return it }
                }

                if (isVideoUrl(url)) {
                    Log.d(TAG, "Vídeo detectado (${request.method}): $url")
                }
                // pelisplusto incrusta un mp4 de relleno (4 s): se ignora.
                if (url.contains("bandriseman") || url.contains("netfl1xx")) {
                    return super.shouldInterceptRequest(view, request)
                }
                if (!request.isForMainFrame && isVideoUrl(url)) {
                    // El preflight CORS (OPTIONS) debe llegar al servidor: si lo cortamos,
                    // el reproductor de la página falla y el token no se valida.
                    if (request.method.equals("OPTIONS", ignoreCase = true)) {
                        return super.shouldInterceptRequest(view, request)
                    }
                    // Guardamos las cabeceras exactas del navegador para repetirlas en ExoPlayer:
                    // los CDN con token devuelven 403 si el Referer/Origin/UA no coinciden.
                    capturedVideoHeaders = HashMap(request.requestHeaders)
                    capturedFromGet = request.method.equals("GET", ignoreCase = true)
                    Log.d(TAG, "Cabeceras capturadas del WebView: ${request.requestHeaders.keys}")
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
        playbackAttempt = 0
        capturedVideoHeaders = emptyMap()
        capturedFromGet = false
        chosenHeaders = null
        resumeOnStart = false
        nextCountdown = 0
        handler.removeCallbacks(nextRunnable)
        player.stop()
        player.clearMediaItems()

        errorPanel.visibility = View.GONE
        loadingPanel.visibility = View.VISIBLE
        playerTopBar.visibility = View.GONE
        audioTracks = emptyList()
        btnQuality.text = getString(R.string.quality_auto)

        handler.removeCallbacks(probeRunnable)
        handler.removeCallbacks(timeoutRunnable)

        // Fuentes cuyo vídeo solo se puede ver pasando por su página (p. ej. Pluto TV).
        val activeSource = SourceRegistry.byId(sourceId)
        if (activeSource != null && (activeSource.webPlayer || activeSource.kind == SourceKind.WEB)) {
            loadWebPlayerSource(activeSource)
            return
        }

        // M2Box: ficha por API y reproducción del primer episodio en MP4.
        if (activeSource != null && activeSource.id == "m2") {
            loadM2Source(activeSource)
            return
        }

        // Animes (LAT/TIO): se elige episodio y se reproduce en el player nativo.
        if (activeSource != null && (activeSource.id == "lat" || activeSource.id == "tio")) {
            loadAnimeSource(activeSource)
            return
        }

        // Páginas nuevas (proveedor HTML): su reproductor se resuelve desde la ficha.
        val htmlSource = activeSource?.takeIf { it.kind == SourceKind.HTML }
        if (htmlSource != null) {
            loadHtmlSource(htmlSource)
            return
        }

        // Si ya tenemos la URL directa del vídeo (descarga offline o enlace resuelto),
        // no hace falta cargar nada en el WebView.
        val directUrl = providedPlayerUrl
        if (!reload && directUrl != null && isVideoUrl(directUrl)) {
            videoFound = true
            loadingPanel.visibility = View.GONE
            playNative(directUrl)
            return
        }

        if (reload) {
            loadPage(lastLoadedUrl ?: pageUrl)
            scheduleProbes()
            return
        }

        // Primero se pide la URL del reproductor incrustado; si no existe,
        // se carga la ficha tal cual y se deja trabajar al sniffer.
        lifecycleScope.launch {
            val playerUrl = providedPlayerUrl ?: withContext(Dispatchers.IO) {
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
            loadPage(lastLoadedUrl!!)
            scheduleProbes()
        }
    }

    /** Resuelve y reproduce un enlace de una fuente HTML (pelisplusto, icuevana3, cuevana3v). */
    /** M2Box: API de ficha + reproducción (MP4 firmado) del primer episodio. */
    private fun loadM2Source(source: Source) {
        val detailPath = pageUrl.substringAfter("/detail/", "").substringBefore('?')
        if (detailPath.isBlank()) {
            fail("Enlace de M2Box no válido.")
            return
        }
        lifecycleScope.launch {
            txtLoadingDetail.text = getString(R.string.loading_checking_source)
            val detail = withContext(Dispatchers.IO) { M2BoxClient.detail(detailPath) }
            if (detail == null) {
                fail("No se pudo leer la ficha de M2Box.")
                return@launch
            }
            lastLoadedUrl = pageUrl
            txtLoadingDetail.text = "Buscando vídeo…"
                val extraSe = intent.getIntExtra("m2se", 0)
            val extraEp = intent.getIntExtra("m2ep", 0)
            val candidates = ArrayList<Pair<Int, Int>>()
            if (extraSe > 0 && extraEp > 0) candidates += extraSe to extraEp
            detail.seasons.forEach { (se, maxEp) -> if (maxEp > 0) candidates += se to 1 }
            candidates += 1 to 1
            candidates += 0 to 0
            var url: String? = null
            for ((se, ep) in candidates.distinct()) {
                url = withContext(Dispatchers.IO) {
                    M2BoxClient.playUrl(detailPath, detail.subjectId, se, ep)
                }
                if (!url.isNullOrBlank()) break
            }
            if (url.isNullOrBlank()) {
                fail("M2Box no entregó el vídeo (puede requerir cuenta o estar limitado).")
                return@launch
            }
            Log.d(TAG, "M2: ${detail.title} -> ${url.take(110)}")
            runOnUiThread {
                // Igual que las demás fuentes: se quita el panel de búsqueda antes
                // de arrancar el reproductor nativo.
                loadingPanel.visibility = View.GONE
                errorPanel.visibility = View.GONE
                playNative(url, fallbackToSiteReferer = true)
            }
        }
    }

    private fun loadHtmlSource(source: Source) {
        // pelisplusto incrusta un MP4 de relleno (4 s); el stream real sale de su /play/.
        if (source.domain.contains("pelisplusto")) {
            val playUrl = pageUrl.trimEnd('/') + "/play/"
            Log.d(TAG, "v1: cargando reproductor $playUrl")
            lastLoadedUrl = playUrl
            loadPage(playUrl, referer = "https://${source.domain}/")
            scheduleProbes()
            pressPlayRepeatedly(attempts = 12)
            return
        }
        lifecycleScope.launch {
            txtLoadingDetail.text = getString(R.string.loading_checking_source)
            val candidates = withContext(Dispatchers.IO) {
                runCatching { HtmlSourceEngine.playbackCandidates(source, pageUrl) }
                    .getOrDefault(emptyList())
            }
            if (videoFound || isFinishing || isDestroyed) return@launch

            val direct = candidates.firstOrNull { it.direct }
            if (direct != null) {
                Log.d(TAG, "Fuente ${source.label}: directo ${direct.url}")
                videoFound = true
                loadingPanel.visibility = View.GONE
                playNative(direct.url)
                return@launch
            }

            val embed = candidates.firstOrNull()?.url
            val target = embed ?: pageUrl
            Log.d(TAG, "Fuente ${source.label}: cargar $target")
            lastLoadedUrl = target
            loadPage(target, referer = "https://${source.domain}/")
            scheduleProbes()
        }
    }

    /**
     * Pluto TV: la página genera la URL firmada del vídeo desde su propio JavaScript.
     * Se carga **oculta**, se pulsa "Reproducir ahora" y se captura el stream para
     * reproducirlo con ExoPlayer (la web nunca se muestra).
     */
    private fun loadWebPlayerSource(source: Source) {
        webPlayerMode = true
        lastLoadedUrl = pageUrl
        val isPluto = pageUrl.contains("pluto.tv")
        val isSeries = isPluto && pageUrl.contains("/shows/")
        Log.d(TAG, "Fuente ${source.label}: serie=$isSeries $pageUrl")
        capturePlutoMedia = true
        loadPage(pageUrl, referer = "https://${source.domain}/")
        if (isSeries) {
            collectPlutoData(attempt = 0)
        } else {
            clickPlutoPlay(attempt = 0)
        }
    }

    // ------------------------------------------------- Selector nativo de Pluto

    /** Pide a la ficha (oculta) la lista de temporadas y episodios. */
    private fun collectPlutoData(attempt: Int) {
        if (videoFound || isFinishing || isDestroyed || attempt > 6) return
        handler.postDelayed({
            if (videoFound || isFinishing) return@postDelayed
            val js = PLUTO_COLLECT_JS
                .replace("__SEASON__", plutoSeasonIndex.toString())
                .replace("__ALLOW__", if (plutoAllowSeasons) "true" else "false")
            runCatching {
                webView.evaluateJavascript(js) { result ->
                    Log.d(TAG, "pluto-data -> ${result?.take(300)}")
                    val raw = result?.trim()
                    if (raw != null && raw.startsWith("\"") && raw.length > 40) {
                        runCatching {
                            val json = org.json.JSONTokener(raw).nextValue() as? String
                            if (!json.isNullOrBlank()) onPlutoData(json)
                        }
                    }
                }
            }
            if (plutoDialogShown) return@postDelayed
            collectPlutoData(attempt + 1)
        }, 4_000)
    }

    /** Muestra los diálogos nativos de temporada y episodio. */
    private fun onPlutoData(json: String) {
        if (isFinishing || isDestroyed) return
        val obj = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return
        val seasons = obj.optJSONArray("seasons")
        val episodes = obj.optJSONArray("episodes")

        if (plutoAllowSeasons && seasons != null && seasons.length() > 0) {
            val labels = ArrayList<String>()
            for (i in 0 until seasons.length()) {
                labels += seasons.optString(i, "Temporada ${i + 1}")
            }
            if (!plutoDialogShown) {
                plutoDialogShown = true
                android.app.AlertDialog.Builder(this)
                    .setTitle("Elige temporada")
                    .setItems(labels.toTypedArray()) { _, which ->
                        plutoSeasonIndex = which
                        plutoDialogShown = false
                        collectPlutoData(attempt = 0)
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            return
        }

        if (episodes != null && episodes.length() > 0) {
            val labels = ArrayList<String>()
            for (i in 0 until episodes.length()) {
                val item = episodes.optJSONObject(i)
                val label = item?.optString("t")?.take(70) ?: "Episodio ${i + 1}"
                if (label.contains("Temporada", true) || label.contains("Selected", true)) continue
                labels += label
            }
            if (!plutoDialogShown) {
                plutoDialogShown = true
                android.app.AlertDialog.Builder(this)
                    .setTitle("Temporada ${plutoSeasonIndex + 1} · elige episodio")
                    .setItems(labels.toTypedArray()) { _, which ->
                        plutoDialogShown = false
                        playPlutoEpisode(which)
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }
    }

    /** Pulsa el episodio elegido en la ficha oculta; el sniffer captura su HLS. */
    private fun playPlutoEpisode(index: Int) {
        Log.d(TAG, "Pluto: episodio $index de la temporada ${plutoSeasonIndex + 1}")
        val js = PLUTO_PLAY_EPISODE_JS
            .replace("__SEASON__", plutoSeasonIndex.toString())
            .replace("__EPISODE__", index.toString())
        runCatching { webView.evaluateJavascript(js, null) }
        handler.postDelayed({ clickPlutoPlay(attempt = 0) }, 1_500)
    }

    /** Pulsa los servidores/idiomas del reproductor de pelisplusto. */
    private fun clickV1Servers(attempt: Int) {
        if (videoFound || isFinishing || isDestroyed || attempt > 8) return
        handler.postDelayed({
            if (videoFound || isFinishing) return@postDelayed
            runCatching {
                webView.evaluateJavascript(V1_SERVERS_JS) { r ->
                    Log.d(TAG, "v1-srv -> $r")
                }
            }
            clickV1Servers(attempt + 1)
        }, 2_500)
    }

    /** Animes (LAT/TIO): lee los episodios de la ficha y encadena el player nativo. */
    private fun loadAnimeSource(source: Source) {
        if (skipEpisodePicker) {
            // Ya viene el episodio concreto desde la ficha.
            lastLoadedUrl = pageUrl
            loadPage(pageUrl, referer = "https://${source.domain}/")
            scheduleProbes()
            pressPlayRepeatedly(attempts = 8)
            return
        }
        Log.d(TAG, "Anime ${source.label}: ${pageUrl}")
        txtLoadingDetail.text = getString(R.string.loading_checking_source)
        loadPage(pageUrl, referer = "https://${source.domain}/")
        handler.postDelayed({
            if (isFinishing) return@postDelayed
            runCatching {
                webView.evaluateJavascript(ANIME_EPISODES_JS) { result ->
                    val episodes = parseAnimeEpisodes(result)
                    if (episodes.isEmpty()) {
                        // Ficha sin episodios: se intenta reproducir la propia página.
                        webView.evaluateJavascript(CLICK_PLAY_JS, null)
                        scheduleProbes()
                    } else {
                        showAnimeEpisodeDialog(source, episodes)
                    }
                }
            }
        }, 5_000)
    }

    /** Limpia etiquetas tipo "Play S1 E274PesadillaPesadilla,Naruto…". */
    private fun cleanEpisodeLabel(raw: String): String {
        var label = raw.replace(Regex("\\s+"), " ").trim()
        label = label.replace(Regex("^Play\\s+S\\d+\\s*E\\d+\\s*", RegexOption.IGNORE_CASE), "")
        label = label.replace(Regex("^T\\d+\\s*E\\d+\\s*"), "")
        val head = label.substringBefore(',').trim()
        if (head.length >= 6 && head.length % 2 == 0) {
            val half = head.substring(0, head.length / 2)
            if (half == head.substring(head.length / 2)) {
                label = label.removePrefix(half).trimStart(',', ' ')
            }
        }
        if (label.contains("See More", true) || label.contains("Selected", true)) return ""
        if (label.startsWith("Temporada", true)) return ""
        return label
    }

    private fun parseAnimeEpisodes(raw: String?): List<Pair<String, String>> {
        if (raw.isNullOrBlank()) return emptyList()
        val text = runCatching {
            if (raw.startsWith("\"")) org.json.JSONTokener(raw).nextValue() as? String else raw
        }.getOrNull() ?: return emptyList()
        val obj = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return emptyList()
        val array = obj.optJSONArray("episodes") ?: return emptyList()
        val list = ArrayList<Pair<String, String>>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("u")
            val label = item.optString("t").ifBlank { "Episodio ${i + 1}" }
            if (url.isNotBlank()) list += label to url
        }
        return list
    }

    private fun showAnimeEpisodeDialog(source: Source, episodes: List<Pair<String, String>>) {
        if (isFinishing || isDestroyed) return
        animeSource = source
        animeEpisodes = episodes
        animeIndex = 0
        animeAttempts = 0
        txtLoadingDetail.text = "Elige episodio"
        android.app.AlertDialog.Builder(this)
            .setTitle("${source.label} · elige episodio")
            .setItems(episodes.map { it.first }.toTypedArray()) { _, which ->
                playAnimeEpisode(source, which)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Reproduce el episodio indicado y, si está caído, prueba el siguiente. */
    private fun playAnimeEpisode(source: Source, index: Int) {
        if (isFinishing || isDestroyed || index >= animeEpisodes.size) return
        animeIndex = index
        animeSource = source
        animeAttempts += 1
        if (animeAttempts > 6) {
            fail("No se pudo abrir ningún episodio de ${source.label}.")
            return
        }
        val url = animeEpisodes[index].second
        Log.d(TAG, "Episodio elegido ($index): $url")
        lastLoadedUrl = url
        loadPage(url, referer = "https://${source.domain}/")
        scheduleProbes()
        pressPlayRepeatedly(attempts = 8)
        handler.postDelayed({
            if (!videoFound && !isFinishing) tryNextAnimeEpisode()
        }, 9_000)
    }

    /** Salta al siguiente episodio (capítulo reportado o sin vídeo). */
    private fun tryNextAnimeEpisode() {
        val source = animeSource ?: return
        if (isFinishing || isDestroyed) return
        val next = animeIndex + 1
        if (next >= animeEpisodes.size || animeAttempts >= 6) {
            fail("No se pudo abrir ningún episodio de ${source.label}.")
            return
        }
        Log.d(TAG, "Siguiente episodio: $next")
        playAnimeEpisode(source, next)
    }

    /** Vuelve a ocultar la ficha de Pluto cuando el vídeo ya va en ExoPlayer. */
    private fun hideWebPlayer() {
        runCatching {
            val pixels = (1 * resources.displayMetrics.density).toInt()
            val params = webView.layoutParams ?: return@runCatching
            params.width = pixels
            params.height = pixels
            webView.layoutParams = params
            webView.alpha = 0.01f
        }
        playerView.visibility = View.VISIBLE
        playerTools.visibility = View.VISIBLE
    }

    /** Pulsa el botón de reproducir de la página hasta que aparezca el stream. */
    private fun clickPlutoPlay(attempt: Int) {
        if (videoFound || isFinishing || isDestroyed || attempt > 10) return
        handler.postDelayed({
            if (videoFound || isFinishing) return@postDelayed
            runCatching {
                webView.evaluateJavascript(PLUTO_PLAY_JS) { result ->
                    Log.d(TAG, "pluto-play -> $result")
                }
            }
            clickPlutoPlay(attempt + 1)
        }, 3_000)
    }

    /** Muestra el WebView a pantalla completa (el player de la página se ve ahí). */
    private fun revealWebPlayer() {
        runCatching {
            webView.alpha = 1f
            val params = webView.layoutParams ?: return@runCatching
            params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT
            params.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
            webView.layoutParams = params
            webView.bringToFront()
        }
        playerView.visibility = View.GONE
        playerTools.visibility = View.GONE
        loadingPanel.visibility = View.GONE
        errorPanel.visibility = View.GONE
    }

    /** Pide a la página (mismo origen y cookies) la URL real del vídeo. */
    private fun requestPlutoStream(attempt: Int) {
        if (videoFound || isFinishing || isDestroyed || attempt > 6) return
        handler.postDelayed({
            if (videoFound || isFinishing) return@postDelayed
            runCatching {
                webView.evaluateJavascript(PLUTO_STREAM_JS) { result ->
                    Log.d(TAG, "pluto-stream -> $result")
                }
            }
            requestPlutoStream(attempt + 1)
        }, 3_500)
    }

    /** Cierra avisos (consentimiento, "descargar app") sin arrancar nada más. */
    private fun dismissObstaclesRepeatedly(attempts: Int) {
        if (attempts <= 0 || isFinishing || isDestroyed) return
        runCatching { webView.evaluateJavascript(DISMISS_JS, null) }
        handler.postDelayed({ dismissObstaclesRepeatedly(attempts - 1) }, 2_000)
    }

    private fun pressPlayRepeatedly(attempts: Int) {
        if (videoFound || attempts <= 0 || isFinishing || isDestroyed) return
        runCatching {
            webView.evaluateJavascript(CLICK_PLAY_JS) { result ->
                Log.d(TAG, "press-play -> $result")
            }
        }
        handler.postDelayed({ pressPlayRepeatedly(attempts - 1) }, 2_500)
    }

    /**
     * Los reproductores incrustados rechazan la carga directa si no viene de la web.
     * WebView permite enviar cabeceras en la petición principal.
     */
    private fun loadPage(url: String, referer: String = SourceConfig.BASE_URL + "/") {        val headers = mapOf(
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
        // Ignora el mp4 de relleno (4 s) de pelisplusto.
        if (url.contains("bandriseman") || url.contains("netfl1xx")) {
            Log.d(TAG, "v1: relleno ignorado")
            return
        }
        if (!isVideoUrl(url)) return
        videoFound = true
        playbackAttempt = 0

        handler.removeCallbacks(probeRunnable)
        handler.removeCallbacks(timeoutRunnable)
        runCatching { webView.stopLoading() }

        errorPanel.visibility = View.GONE
        txtLoadingDetail.text = getString(R.string.loading_checking_source)
        loadingPanel.visibility = View.VISIBLE

        // Muchos CDN aceptan la URL solo con una combinación concreta de cabeceras.
        // Si ya capturamos el GET real del navegador no hace falta probar nada;
        // solo se prueban variantes cuando lo capturado es un preflight u otra cosa.
        val fromGet = capturedFromGet
        val candidates = if (fromGet) emptyList() else headerCandidates(url)
        lifecycleScope.launch {
            val (headers, name) = if (fromGet) {
                null to "capturadas del GET del navegador"
            } else {
                withContext(Dispatchers.IO) { probeHeaders(url, candidates) }
            }
            if (isFinishing || isDestroyed) return@launch
            if (webPlayerMode) hideWebPlayer()
            Log.d(TAG, "Combinación de cabeceras elegida: $name")
            chosenHeaders = headers
            loadingPanel.visibility = View.GONE
            playNative(url)
            // El player de la página ya puede arrancar (dejamos pasar su preflight CORS):
            // lo silenciamos para que no suene nada por detrás del reproductor nativo.
            runCatching {
                webView.evaluateJavascript(
                    "(function(){try{var v=document.querySelectorAll('video');for(var i=0;i<v.length;i++){try{v[i].muted=true;v[i].pause();}catch(e){}}}catch(e){}})()",
                    null
                )
            }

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
    }

    private data class HeaderCandidate(val name: String, val headers: Map<String, String>)

    private fun sanitizedCapturedHeaders(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        capturedVideoHeaders.forEach { (key, value) ->
            val lower = key.lowercase()
            if (lower == "host" || lower == "connection" || lower == "range" ||
                lower == "accept-encoding" || lower == "content-length"
            ) {
                return@forEach
            }
            out[key] = value
        }
        return out
    }

    private fun headerCandidates(videoUrl: String): List<HeaderCandidate> {
        val embedUrl = webView.url ?: lastLoadedUrl ?: pageUrl
        val embedOrigin = SourceConfig.refererFor(embedUrl).trimEnd('/')
        val siteOrigin = SourceConfig.refererFor(pageUrl).trimEnd('/')
        val cookie = runCatching { CookieManager.getInstance().getCookie(videoUrl) }.getOrNull()
        val userAgent = webView.settings.userAgentString
        val media = linkedMapOf("User-Agent" to userAgent, "Accept" to "*/*")

        val candidates = ArrayList<HeaderCandidate>()
        candidates += HeaderCandidate("capturadas", sanitizedCapturedHeaders())
        candidates += HeaderCandidate("simple", LinkedHashMap(media))
        candidates += HeaderCandidate(
            "ref-embed",
            LinkedHashMap(media).apply { put("Referer", embedUrl) }
        )
        candidates += HeaderCandidate(
            "sec-fetch-video",
            LinkedHashMap(media).apply {
                put("Referer", embedUrl)
                put("Sec-Fetch-Dest", "video")
                put("Sec-Fetch-Mode", "no-cors")
                put("Sec-Fetch-Site", "cross-site")
            }
        )
        candidates += HeaderCandidate(
            "origin-embed",
            LinkedHashMap(media).apply {
                put("Referer", embedUrl)
                put("Origin", embedOrigin)
            }
        )
        candidates += HeaderCandidate(
            "ref-site",
            LinkedHashMap(media).apply { put("Referer", "$siteOrigin/") }
        )
        if (!cookie.isNullOrBlank()) {
            candidates += HeaderCandidate(
                "cookie",
                LinkedHashMap(media).apply {
                    put("Referer", embedUrl)
                    put("Cookie", cookie)
                }
            )
        }
        return candidates
    }

    /** Prueba cada combinación (solo red, sin tocar el WebView) y devuelve la primera 2xx. */
    private fun probeHeaders(
        videoUrl: String,
        candidates: List<HeaderCandidate>
    ): Pair<Map<String, String>?, String> {
        val isPlaylist = videoUrl.contains(".m3u8", ignoreCase = true)
        for (candidate in candidates) {
            val code = runCatching {
                val request = Request.Builder().url(videoUrl).apply {
                    candidate.headers.forEach { (key, value) -> header(key, value) }
                    if (!isPlaylist) header("Range", "bytes=0-2047")
                }.build()
                httpClient.newCall(request).execute().use { it.code }
            }.getOrNull()
            Log.d(TAG, "PRUEBA ${candidate.name} -> HTTP $code")
            if (code != null && code in 200..299) {
                return candidate.headers to candidate.name
            }
        }
        return null to "ninguna (se usan las capturadas)"
    }

    private inner class VideoBridge {
        @JavascriptInterface
        fun pluto(json: String?) {
            if (json.isNullOrBlank()) return
            runOnUiThread { onPlutoData(json) }
        }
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
        txtLoadingDetail.text = getString(R.string.loading_embedded_player)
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
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(lastLoadedUrl ?: pageUrl))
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

    private fun prefs() = getSharedPreferences("vmox_player_prefs", MODE_PRIVATE)

    // ---------------------------------------------------------------- Ciclo de vida

    @Deprecated("Deprecated in Android; use the back dispatcher in new activities.")
    override fun onStart() {
        super.onStart()
        if (::player.isInitialized && resumeOnStart) {
            player.play()
        }
    }

    override fun onStop() {
        super.onStop()
        saveProgress()
        if (::player.isInitialized) {
            resumeOnStart = player.playWhenReady
            player.pause()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (videoFound) saveProgress()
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
        /** Intenta arrancar el reproductor de la página (Pluto TV y similares). */
        /**
         * Consulta StreamingUrl desde la propia página (mismo origen y cookies), que es
         * lo único que el servidor acepta, y entrega la URL del vídeo al reproductor.
         */
        private const val PLUTO_STREAM_JS = """
            (function(){
              try{
                var m = location.pathname.match(/\/(?:movies|shows)\/([0-9a-fA-F]{24})/);
                if(!m){ console.log('pluto: sin id en ' + location.pathname); return 'noid'; }
                var id = m[1];
                var vars = JSON.stringify({params:{appVersion:'10.12.1266',contentId:id,contentType:'vod',drm:'widevine',drmLevel:'L3',streamType:'stitcher'}});
                var ext = JSON.stringify({tnPersistedDocumentHash:'d2210e84a51ed4a4382c15720a7366ee955d6354ee76039f58a34ecf274134b7'});
                var url = '/api/tn/app-shell/graphql/?operationName=StreamingUrl&variables=' + encodeURIComponent(vars) + '&extensions=' + encodeURIComponent(ext);
                fetch(url, {headers:{'x-apollo-operation-name':'StreamingUrl','apollo-require-preflight':'true'}})
                  .then(function(r){return r.text();})
                  .then(function(t){
                    try{
                      var j = JSON.parse(t);
                      var s = j && j.data && j.data.streamingUrl;
                      var u = s && (s.url || (s.stitched && s.stitched.paths && s.stitched.paths[0] && s.stitched.paths[0].path));
                      console.log('pluto: ' + t.slice(0,200));
                      if(u){ VmoxBridge.report(u); } else { console.log('pluto sin url'); }
                    }catch(e){ console.log('pluto parse ' + e.message); }
                  })
                  .catch(function(e){ console.log('pluto fetch ' + e.message); });
                return 'ok';
              }catch(e){ return 'err'; }
            })()
        """

        /** Lee temporadas y episodios de la ficha (WebView oculto). */
        private const val PLUTO_COLLECT_JS = """
            (function(){
              try{
                var txt=function(e){return ((e.textContent||'')+'').replace(/\s+/g,' ').trim();};
                var seasonIdx=__SEASON__; var allowSeasons=__ALLOW__;
                var nodes=document.querySelectorAll('[data-testid="season-selector"] li a,[data-testid="season-selector"] li button,[data-testid="season-selector"] li');
                var seasons=[]; var seen={};
                for(var i=0;i<nodes.length;i++){var t=txt(nodes[i]); var mm=t.match(/^(temporada\s*\d+)/i); if(mm&&!seen[mm[1].toLowerCase()]){seen[mm[1].toLowerCase()]=1;seasons.push(mm[1]);}}
                if(!allowSeasons){seasons=[];}
                if(seasonIdx>0){
                  var k=0;
                  for(var j=0;j<nodes.length;j++){var tt=txt(nodes[j]); if(/^temporada\s*\d+/i.test(tt)){ if(k===seasonIdx){nodes[j].click();} k++; }}
                  return JSON.stringify({seasons:[], episodes:[]});
                }
                var eps=[]; var seenE={};
                var items=document.querySelectorAll('[data-testid*="episode" i],a[href*="/episode"]');
                for(var m=0;m<items.length;m++){var et=txt(items[m]); if(et.length>2&&!seenE[et]){seenE[et]=1;eps.push({t:et.slice(0,80)});}}
                return JSON.stringify({seasons:seasons, episodes:eps});
              }catch(e){return JSON.stringify({seasons:[],episodes:[]});}
            })()
        """

        /** Pulsa el episodio elegido en la ficha oculta. */
        private const val PLUTO_PLAY_EPISODE_JS = """
            (function(){
              try{
                var txt=function(e){return ((e.textContent||'')+'').replace(/\s+/g,' ').trim();};
                var seasonIdx=__SEASON__; var allowSeasons=__ALLOW__; var episodeIdx=__EPISODE__;
                var nodes=document.querySelectorAll('[data-testid="season-selector"] li a,[data-testid="season-selector"] li button,[data-testid="season-selector"] li');
                var k=0;
                for(var j=0;j<nodes.length;j++){var tt=txt(nodes[j]); if(/^temporada\s*\d+/i.test(tt)){ if(k===seasonIdx){nodes[j].click();break;} k++; }}
                setTimeout(function(){
                  try{
                    var title=document.querySelector('[data-testid="episodes-grid-title"]');
                    var root=title?title.parentElement:document.body;
                    var items=root.querySelectorAll('a,button,[role="button"],li');
                    var e=0;
                    for(var m=0;m<items.length;m++){var et=txt(items[m]); if(/^s\d+\s*e\d+/i.test(et)||/episodio\s*\d+/i.test(et)){ if(e===episodeIdx){items[m].click();return;} e++; }}
                  }catch(err){}
                }, 2500);
                return 'ok';
              }catch(e){return 'err';}
            })()
        """

        /** Lee los episodios de una ficha de anime (LAT/TIO). */
        /** Pulsa "Latino/Español/Opción/Servidor" en el reproductor de pelisplusto. */
        private const val V1_SERVERS_JS = """
            (function(){
              try{
                var txt=function(e){return ((e.textContent||'')+'').replace(/\s+/g,' ').trim().toLowerCase();};
                var all=document.querySelectorAll('li,button,div[role="button"]');
                for(var i=0;i<all.length;i++){
                  var t=txt(all[i]);
                  if(/^(latino|español|castellano|opci[oó]n|servidor)/.test(t)){all[i].click();return 'click:'+t.slice(0,25);}
                }
                return 'none';
              }catch(e){return 'err';}
            })()
        """

        private const val ANIME_EPISODES_JS = """
            (function(){
              try{
                var out=[];var seen={};
                var a=document.querySelectorAll('a[href*="/ver/"]');
                for(var i=0;i<a.length;i++){
                  var u=a[i].href; if(!u||seen[u])continue; seen[u]=1;
                  var t=((a[i].textContent||'')+'').replace(/\s+/g,' ').trim();
                  if(!t) t='Episodio '+(out.length+1);
                  out.push({t:t.slice(0,60),u:u});
                }
                return JSON.stringify({episodes:out.slice(0,400)});
              }catch(e){return JSON.stringify({episodes:[]});}
            })()
        """

        /** Pulsa "Reproducir ahora"/"Resume" en la ficha de Pluto. */
        private const val PLUTO_PLAY_JS = """
            (function(){
              try{
                var txt=function(el){return ((el.textContent||el.innerText||'')+'').replace(/\s+/g,' ').trim().toLowerCase();};
                var all=document.querySelectorAll('button,a,[role="button"]');
                for(var i=0;i<all.length;i++){
                  var t=txt(all[i]);
                  if(t.indexOf('seguir en sitio')>=0||t.indexOf('continuar en la web')>=0){all[i].click();continue;}
                  if(t.indexOf('reproducir ahora')>=0||t.indexOf('reanudar')>=0||t.indexOf('resume ' )>=0||t.indexOf('play s')>=0||t.indexOf('ver ahora')>=0){all[i].click();return 'click';}
                }
                return 'none';
              }catch(e){return 'err';}
            })()
        """

        /** Solo cierra avisos de la página; no pulsa play. */
        private const val DISMISS_JS = """
            (function(){
              try{
                var txt=function(el){return ((el.textContent||el.innerText||'')+'').replace(/\s+/g,' ').trim().toLowerCase();};
                var all=document.querySelectorAll('button,a,div[role="button"]');
                for(var i=0;i<all.length;i++){
                  var t=txt(all[i]);
                  if(t.indexOf('seguir en sitio')>=0||t.indexOf('seguir en el sitio')>=0||t.indexOf('continuar en la web')>=0||t.indexOf('stay on')>=0||t.indexOf('continue on web')>=0||t==='aceptar'||t==='acepto'||t==='entendido'||t==='accept all'){all[i].click();return 'ok';}
                }
                return 'none';
              }catch(e){return 'err';}
            })()
        """

        private const val CLICK_PLAY_JS = """
            (function(){
              try{
                var txt=function(el){return ((el.textContent||el.innerText||'')+'').replace(/\s+/g,' ').trim().toLowerCase();};
                var nav=document.querySelectorAll('button,a,div[role="button"]');
                for(var n=0;n<nav.length;n++){
                  var nt=txt(nav[n]);
                  if(nt.indexOf('seguir en sitio')>=0||nt.indexOf('seguir en el sitio')>=0||nt.indexOf('continuar en la web')>=0||nt.indexOf('stay on')>=0||nt.indexOf('continue on web')>=0){nav[n].click();return 'dismiss';}
                }
                if(!window.__vmoxEp){
                  var all=document.querySelectorAll('button,a,[role="button"]');
                  for(var e=0;e<all.length;e++){
                    var et=txt(all[e]);
                    if(et.indexOf('play s')>=0||et.indexOf('reproducir s')>=0||et.indexOf('ver ahora')>=0||et.indexOf('watch now')>=0||et.indexOf('ver episodio')>=0){window.__vmoxEp=1;all[e].click();return 'episode';}
                  }
                }
                var v=document.querySelector('video');
                if(v){
                  try{v.muted=true;}catch(e){}
                  var p=v.play();
                  if(p&&p.catch)p.catch(function(){});
                  setTimeout(function(){try{v.muted=false;}catch(e){}},1500);
                  return 'video';
                }
                var sels=['button[aria-label*="eproducir" i]','button[aria-label*="Play" i]','[data-testid*="play" i]','[data-testid*="watch" i]','[class*="play-button" i]','[class*="playButton" i]'];
                for(var i=0;i<sels.length;i++){var el=document.querySelector(sels[i]);if(el){el.click();return 'click';}}
                return 'none';
              }catch(e){return 'err';}
            })()"""
        const val EXTRA_PAGE_URL = "com.appsmarttechnology.vmoxplay.PAGE_URL"
        const val EXTRA_PLAYER_URL = "com.appsmarttechnology.vmoxplay.PLAYER_URL"
        const val EXTRA_SOURCE_ID = "com.appsmarttechnology.vmoxplay.SOURCE_ID"
        const val EXTRA_HISTORY_KEY = "com.appsmarttechnology.vmoxplay.HISTORY_KEY"
        const val EXTRA_TITLE = "com.appsmarttechnology.vmoxplay.TITLE"
        const val EXTRA_SUBTITLE = "com.appsmarttechnology.vmoxplay.SUBTITLE"
        const val EXTRA_POSTER = "com.appsmarttechnology.vmoxplay.POSTER"
        const val EXTRA_NEXT_URL = "com.appsmarttechnology.vmoxplay.NEXT_URL"
        const val EXTRA_NEXT_KEY = "com.appsmarttechnology.vmoxplay.NEXT_KEY"
        const val EXTRA_NEXT_LABEL = "com.appsmarttechnology.vmoxplay.NEXT_LABEL"
        const val EXTRA_NEXT_POSTER = "com.appsmarttechnology.vmoxplay.NEXT_POSTER"
        const val KEY_SPEED = "playback_speed"

        private const val SUBTITLE_GROUP = 2
        private const val SUBTITLES_OFF = 0
        private const val AUDIO_GROUP = 3
        private const val AUDIO_AUTO = 0
        private const val SKIP_INTERVAL_MS = 10_000L

        private const val TAG = "VMOXPlayer"

        private const val PICK_TIMEOUT_MS = 32_000L
        private const val PROBE_INTERVAL_MS = 2_500L
        private const val MAX_PROBES = 14
        private const val MAX_IFRAME_HOPS = 2
        private const val SAVE_INTERVAL_MS = 5_000L
        private const val NOTICE_MS = 2_800L

        private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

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
