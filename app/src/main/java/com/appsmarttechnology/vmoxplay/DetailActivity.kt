package com.appsmarttechnology.vmoxplay

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import coil.load
import com.appsmarttechnology.vmoxplay.data.CastMember
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.catalog.HtmlDetailLoader
import com.appsmarttechnology.vmoxplay.data.catalog.M2BoxClient
import com.appsmarttechnology.vmoxplay.data.catalog.Source
import com.appsmarttechnology.vmoxplay.data.EpisodeItem
import com.appsmarttechnology.vmoxplay.data.FavoriteEntry
import com.appsmarttechnology.vmoxplay.data.FavoritesStore
import com.appsmarttechnology.vmoxplay.data.HistoryStore
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import com.appsmarttechnology.vmoxplay.data.TitleDetails
import com.appsmarttechnology.vmoxplay.ui.TimeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pantalla 2: ficha de la película o serie.
 *
 * Película: sinopsis, reparto y botón de reproducción (con "reanudar" si hay historial).
 * Serie: selector de temporadas y listado de episodios con su enlace de reproductor.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class DetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PAGE_URL = "com.appsmarttechnology.vmoxplay.DETAIL_PAGE_URL"
        const val EXTRA_TITLE = "com.appsmarttechnology.vmoxplay.DETAIL_TITLE"
        const val EXTRA_POSTER = "com.appsmarttechnology.vmoxplay.DETAIL_POSTER"
        const val EXTRA_SOURCE_ID = "com.appsmarttechnology.vmoxplay.DETAIL_SOURCE_ID"
    }

    private lateinit var historyStore: HistoryStore
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var imgBackdrop: ImageView
    private lateinit var imgPoster: ImageView
    private lateinit var txtTitle: TextView
    private lateinit var txtMeta: TextView
    private lateinit var txtGenres: TextView
    private lateinit var btnPlay: Button
    private lateinit var btnFavorite: Button
    private lateinit var txtOverview: TextView
    private lateinit var txtCastTitle: TextView
    private lateinit var castScroll: View
    private lateinit var castContainer: LinearLayout
    private lateinit var seriesSection: View
    private lateinit var seasonsContainer: LinearLayout
    private lateinit var episodesContainer: LinearLayout
    private lateinit var detailProgress: ProgressBar
    private lateinit var txtDetailError: TextView

    private var pageUrl: String = ""
    private var details: TitleDetails? = null
    private var selectedSeason: Int = 1
    private val episodesCache = HashMap<Int, List<EpisodeItem>>()
    private var sourceId: String? = null
    private var genericEpisodes: List<EpisodeItem> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)
        historyStore = HistoryStore(this)
        favoritesStore = FavoritesStore(this)

        pageUrl = intent.getStringExtra(EXTRA_PAGE_URL).orEmpty()
        sourceId = intent.getStringExtra(EXTRA_SOURCE_ID)
        if (pageUrl.isBlank()) {
            finish()
            return
        }

        imgBackdrop = findViewById(R.id.imgBackdrop)
        imgPoster = findViewById(R.id.imgPoster)
        txtTitle = findViewById(R.id.txtTitle)
        txtMeta = findViewById(R.id.txtMeta)
        txtGenres = findViewById(R.id.txtGenres)
        btnPlay = findViewById(R.id.btnPlay)
        btnFavorite = findViewById(R.id.btnFavorite)
        btnFavorite.setOnClickListener { toggleFavorite() }
        txtOverview = findViewById(R.id.txtOverview)
        txtCastTitle = findViewById(R.id.txtCastTitle)
        castScroll = findViewById(R.id.castScroll)
        castContainer = findViewById(R.id.castContainer)
        seriesSection = findViewById(R.id.seriesSection)
        seasonsContainer = findViewById(R.id.seasonsContainer)
        episodesContainer = findViewById(R.id.episodesContainer)
        detailProgress = findViewById(R.id.detailProgress)
        txtDetailError = findViewById(R.id.txtDetailError)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        // Datos provisionales venidos de la búsqueda mientras llega la ficha.
        txtTitle.text = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        imgPoster.load(intent.getStringExtra(EXTRA_POSTER)) {
            placeholder(R.color.panel_high)
            error(R.color.panel_high)
        }

        loadDetails()
    }

    private fun loadDetails() {
        val source = com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry.byId(sourceId)
        if (source != null && source.domain != "pelisplustv.online") {
            bindGeneric(source)
            return
        }
        detailProgress.isVisible = true
        txtDetailError.isVisible = false
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.details(pageUrl) }.getOrNull()
            }
            detailProgress.isVisible = false
            if (loaded == null) {
                txtDetailError.isVisible = true
                txtDetailError.text = getString(R.string.detail_error)
                return@launch
            }
            details = loaded
            bind(loaded)
        }
    }

    /** Ficha genérica (anime HTML): mismos componentes que la ficha de P1. */
    private fun bindGeneric(source: Source) {
        if (source.id == "m2") {
            bindM2(source)
            return
        }
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                runCatching { HtmlDetailLoader.load(source, pageUrl) }.getOrNull()
            }
            if (data == null) {
                finish()
                return@launch
            }
            genericEpisodes = data.episodes
            details = data.details
            detailProgress.isVisible = false
            txtDetailError.isVisible = false
            bind(data.details)
            buildSeasons(data.details)
            renderEpisodes(data.episodes)
        }
    }

    /** Ficha de M2Box: temporadas y episodios desde su API. */
    private fun bindM2(source: Source) {
        val detailPath = pageUrl.substringAfter("/detail/", "").substringBefore('?')
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) { M2BoxClient.detail(detailPath) }
            if (data == null) {
                finish()
                return@launch
            }
            val episodes = ArrayList<EpisodeItem>()
            data.seasons.forEach { (se, maxEp) ->
                for (ep in 1..maxEp) {
                    episodes += EpisodeItem(
                        season = se,
                        number = ep,
                        title = "Episodio $ep",
                        overview = null,
                        runtimeMinutes = null,
                        stillUrl = null,
                        playerUrl = null,
                        playable = true,
                        key = "$pageUrl?se=$se&ep=$ep"
                    )
                }
            }
            genericEpisodes = episodes
            details = TitleDetails(
                key = pageUrl,
                kind = if (data.kind == "Película") "pelicula" else "serie",
                title = data.title,
                overview = data.overview,
                year = data.year,
                runtimeMinutes = null,
                rating = null,
                posterUrl = data.posterUrl,
                backdropUrl = null,
                genres = emptyList(),
                cast = emptyList<CastMember>(),
                seasons = data.seasons.map { (se, count) ->
                    com.appsmarttechnology.vmoxplay.data.SeasonInfo(
                        number = se,
                        name = "Temporada $se",
                        episodeCount = count,
                        posterUrl = data.posterUrl
                    )
                },
                episodeItemId = null
            )
            detailProgress.isVisible = false
            txtDetailError.isVisible = false
            bind(details!!)
            buildSeasons(details!!)
            renderEpisodes(episodes)
        }
    }

    private fun bind(data: TitleDetails) {
        val host = runCatching { android.net.Uri.parse(data.key).host }.getOrNull()
        val sourceLabel =
            com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry.labelOfHost(host)

        txtTitle.text = data.title
        txtMeta.text = listOfNotNull(
            data.year,
            data.runtimeMinutes?.let { "$it min" },
            data.rating?.let { "★ $it" },
            if (data.isSeries) "Serie" else "Película",
            sourceLabel?.let { "fuente $it" }
        ).joinToString(" · ")
        txtGenres.text = data.genres.joinToString(" · ")
        txtGenres.isVisible = data.genres.isNotEmpty()
        txtOverview.text = data.overview.orEmpty()
        txtOverview.isVisible = !data.overview.isNullOrBlank()

        imgPoster.load(data.posterUrl) {
            placeholder(R.color.panel_high)
            error(R.color.panel_high)
            crossfade(true)
        }
        imgBackdrop.load(data.backdropUrl ?: data.posterUrl) {
            placeholder(R.color.panel_high)
            error(R.color.panel_high)
            crossfade(true)
        }

        bindCast(data.cast)
        updateFavoriteIcon(favoritesStore.contains(data.key))

        if (data.isSeries) {
            btnPlay.isVisible = false
            seriesSection.isVisible = true
            selectedSeason = data.seasons.firstOrNull()?.number ?: 1
            buildSeasons(data)
            loadEpisodes()
        } else {
            btnPlay.isVisible = true
            seriesSection.isVisible = false
            val history = historyStore.find(pageUrl)
            btnPlay.text = if (history?.hasProgress == true) {
                "▶  Reanudar desde ${TimeText.format(history.positionMs)}"
            } else {
                "▶  Reproducir"
            }
            btnPlay.setOnClickListener {
                play(
                    pageUrl = data.key,
                    title = data.title,
                    episode = null,
                    poster = data.posterUrl,
                    historyKey = data.key,
                    next = null
                )
            }
        }
    }

    // ---------------------------------------------------------------- Favoritos

    private fun toggleFavorite() {
        val data = details ?: return
        val added = favoritesStore.toggle(
            FavoriteEntry(
                title = data.title,
                pageUrl = data.key,
                posterUrl = data.posterUrl,
                year = data.year,
                kind = if (data.isSeries) "Serie" else "Película"
            )
        )
        updateFavoriteIcon(added)
        Toast.makeText(
            this,
            if (added) "Añadido a Mi lista" else "Quitado de Mi lista",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun updateFavoriteIcon(isFavorite: Boolean) {
        btnFavorite.text = if (isFavorite) "★" else "☆"
    }

    private fun bindCast(cast: List<CastMember>) {
        castContainer.removeAllViews()
        castScroll.isVisible = cast.isNotEmpty()
        txtCastTitle.isVisible = cast.isNotEmpty()

        val photoSize = dp(72)
        cast.take(12).forEach { member ->
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(photoSize, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { marginEnd = dp(10) }
            }
            val photo = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(photoSize, photoSize)
                background = ContextCompat.getDrawable(this@DetailActivity, R.drawable.bg_poster)
                clipToOutline = true
                scaleType = ImageView.ScaleType.CENTER_CROP
                load(member.photoUrl) {
                    placeholder(R.color.panel_high)
                    error(R.color.panel_high)
                }
            }
            val name = TextView(this).apply {
                text = member.name
                setTextColor(ContextCompat.getColor(this@DetailActivity, R.color.text_primary))
                textSize = 10f
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            }
            column.addView(photo)
            column.addView(name)
            castContainer.addView(column)
        }
    }

    private fun buildSeasons(data: TitleDetails) {
        seasonsContainer.removeAllViews()
        data.seasons.forEach { season ->
            val selected = season.number == selectedSeason
            val chip = TextView(this).apply {
                text = if (season.episodeCount > 0) {
                    "${season.name} (${season.episodeCount})"
                } else {
                    season.name
                }
                textSize = 11f
                setTextColor(
                    ContextCompat.getColor(
                        this@DetailActivity,
                        if (selected) R.color.on_accent else R.color.text_primary
                    )
                )
                background = ContextCompat.getDrawable(
                    this@DetailActivity,
                    if (selected) R.drawable.bg_button else R.drawable.bg_input
                )
                setPadding(dp(14), dp(9), dp(14), dp(9))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    if (selectedSeason != season.number) {
                        selectedSeason = season.number
                        buildSeasons(data)
                        loadEpisodes()
                    }
                }
            }
            seasonsContainer.addView(chip)
        }
    }

    private fun loadEpisodes() {
        if (genericEpisodes.isNotEmpty()) {
            renderEpisodes(genericEpisodes)
            return
        }
        val data = details ?: return
        val itemId = data.episodeItemId ?: return
        val season = selectedSeason

        episodesCache[season]?.let {
            renderEpisodes(it)
            return
        }

        episodesContainer.removeAllViews()
        episodesContainer.addView(hint("Cargando episodios…"))

        lifecycleScope.launch {
            val episodes = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.episodes(itemId, season) }.getOrDefault(emptyList())
            }
            if (selectedSeason != season) return@launch
            episodesCache[season] = episodes
            renderEpisodes(episodes)
        }
    }

    private fun renderEpisodes(episodes: List<EpisodeItem>) {
        episodesContainer.removeAllViews()
        if (episodes.isEmpty()) {
            episodesContainer.addView(hint("No hay episodios disponibles en esta temporada."))
            return
        }

        val data = details ?: return
        episodes.forEach { episode ->
            val row = LayoutInflater.from(this)
                .inflate(R.layout.item_episode, episodesContainer, false)

            row.findViewById<TextView>(R.id.txtEpisodeLabel).text = episode.label
            row.findViewById<TextView>(R.id.txtEpisodeTitle).text = episode.title
            row.findViewById<TextView>(R.id.txtEpisodeMeta).text = listOfNotNull(
                episode.runtimeMinutes?.let { "$it min" },
                "Temporada ${episode.season}"
            ).joinToString(" · ")
            val overview = row.findViewById<TextView>(R.id.txtEpisodeOverview)
            overview.text = episode.overview.orEmpty()
            overview.isVisible = !episode.overview.isNullOrBlank()
            row.findViewById<ImageView>(R.id.imgStill).load(episode.stillUrl) {
                placeholder(R.color.panel_high)
                error(R.color.panel_high)
            }

            row.alpha = if (episode.playable) 1f else 0.45f
            row.setOnClickListener {
                if (!episode.playable) {
                    Toast.makeText(this, "Este episodio no está disponible.", Toast.LENGTH_SHORT)
                        .show()
                    return@setOnClickListener
                }
                lifecycleScope.launch {
                    val next = findNextEpisode(data, episode)
                    play(
                        pageUrl = data.key,
                        title = data.title,
                        episode = episode,
                        poster = episode.stillUrl ?: data.posterUrl,
                        historyKey = absolute(episode.key),
                        next = next
                    )
                }
            }
            episodesContainer.addView(row)
        }
    }

    /** Siguiente episodio: el de después en la temporada o el primero de la siguiente. */
    private suspend fun findNextEpisode(data: TitleDetails, episode: EpisodeItem): EpisodeItem? {
        val itemId = data.episodeItemId ?: return null
        val cached = episodesCache[episode.season]
        if (cached != null) {
            val index = cached.indexOfFirst { it.number == episode.number }
            if (index >= 0) {
                cached.getOrNull(index + 1)?.let { return it }
            }
        }
        val nextSeason = data.seasons.firstOrNull { it.number > episode.season }?.number ?: return null
        val seasonEpisodes = withContext(Dispatchers.IO) {
            runCatching { CatalogApi.episodes(itemId, nextSeason) }.getOrDefault(emptyList())
        }
        episodesCache[nextSeason] = seasonEpisodes
        return seasonEpisodes.firstOrNull()
    }

    private fun absolute(url: String): String =
        if (url.startsWith("http")) url else SourceConfig.BASE_URL + url

    private fun play(
        pageUrl: String,
        title: String,
        episode: EpisodeItem?,
        poster: String?,
        historyKey: String,
        next: EpisodeItem?
    ) {
        val source = com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry.byId(sourceId)
        val effectivePageUrl = when {
            source != null && source.domain != "pelisplustv.online" &&
                !episode?.playerUrl.isNullOrBlank() -> episode.playerUrl.orEmpty()
            else -> pageUrl
        }
        val sourceObj = com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry.byId(sourceId)
        val intent = Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_PAGE_URL, effectivePageUrl)
            .putExtra(PlayerActivity.EXTRA_SOURCE_ID, sourceId.orEmpty())
            .putExtra("m2se", if (sourceObj?.id == "m2") episode?.season ?: 0 else 0)
            .putExtra("m2ep", if (sourceObj?.id == "m2") episode?.number ?: 0 else 0)
            .putExtra("skipEpisodePicker", source != null && effectivePageUrl.contains("/ver/"))
            .putExtra(PlayerActivity.EXTRA_HISTORY_KEY, historyKey)
            .putExtra(PlayerActivity.EXTRA_TITLE, title)
            .putExtra(PlayerActivity.EXTRA_SUBTITLE, episode?.label.orEmpty())
            .putExtra(PlayerActivity.EXTRA_POSTER, poster.orEmpty())
            .putExtra(PlayerActivity.EXTRA_PLAYER_URL, episode?.playerUrl.orEmpty())
            .putExtra(PlayerActivity.EXTRA_NEXT_URL, next?.playerUrl.orEmpty())
            .putExtra(PlayerActivity.EXTRA_NEXT_KEY, next?.let { absolute(it.key) }.orEmpty())
            .putExtra(PlayerActivity.EXTRA_NEXT_LABEL, next?.label.orEmpty())
            .putExtra(PlayerActivity.EXTRA_NEXT_POSTER, next?.stillUrl.orEmpty())
        startActivity(intent)
    }

    private fun hint(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(this@DetailActivity, R.color.text_muted))
        textSize = 12f
        setPadding(0, dp(12), 0, dp(12))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
