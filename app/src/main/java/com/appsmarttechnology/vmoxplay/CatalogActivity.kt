package com.appsmarttechnology.vmoxplay

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.SourceConfig
import com.appsmarttechnology.vmoxplay.data.catalog.HtmlSourceEngine
import com.appsmarttechnology.vmoxplay.data.catalog.M2BoxClient
import com.appsmarttechnology.vmoxplay.data.catalog.PlutoEngine
import com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry
import com.appsmarttechnology.vmoxplay.ui.MovieAdapter
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Galería de una sección (Películas, Series, Doramas o Animes) con buscador y chips de género. */
class CatalogActivity : AppCompatActivity() {

    private var kind: String = "movie"
    private var nextPage: Int? = 1
    private var loading = false
    private var selectedGenre: String? = null
    private var genrePage: Int = 1
    private var genreHasMore: Boolean = true
    private var genreLoading: Boolean = false
    private var doramaPage: Int = 1
    private var doramaHasMore: Boolean = true
    private val loaded = ArrayList<SearchResult>()
    private val v3Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }
    private val chipsData = ArrayList<Pair<String, String>>()
    private lateinit var adapter: MovieAdapter
    private lateinit var progress: ProgressBar
    private lateinit var chipsContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_catalog)

        kind = intent.getStringExtra(EXTRA_KIND) ?: "movie"
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Catálogo"

        findViewById<TextView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtCatalogTitle).text = title
        progress = findViewById(R.id.progressCatalog)
        chipsContainer = findViewById(R.id.chipsContainer)

        val recycler = findViewById<RecyclerView>(R.id.recyclerCatalog)
        recycler.layoutManager = GridLayoutManager(this, 3)
        adapter = MovieAdapter(::openDetail, showKind = false)
        recycler.adapter = adapter

        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val lm = rv.layoutManager as? GridLayoutManager ?: return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 6) loadNext()
            }
        })

        BottomBar.bind(this, kind)

        val catalogSearch = findViewById<EditText>(R.id.catalogSearch)
        findViewById<TextView>(R.id.btnCatalogSearch).setOnClickListener {
            hideKeyboard(catalogSearch)
            runSearch(catalogSearch.text.toString().trim())
        }
        catalogSearch.setOnEditorActionListener { _, _, _ ->
            hideKeyboard(catalogSearch)
            runSearch(catalogSearch.text.toString().trim())
            true
        }

        loadGenres()
        loadNext()
    }

    /** Oculta el teclado al buscar para que no tape la galería. */
    private fun hideKeyboard(view: EditText) {
        val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        // "Siempre oculto": impide que el sistema vuelva a abrir el teclado al buscar.
        window.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        WindowInsetsControllerCompat(window, view).hide(WindowInsetsCompat.Type.ime())
        view.clearFocus()
        // Se quita el foco del campo para que el IME no se vuelva a abrir.
        findViewById<android.view.View>(android.R.id.content).apply {
            isFocusableInTouchMode = true
            requestFocus()
        }
        // El token del decorView es el que de verdad cierra el IME en todas las versiones.
        imm?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        view.postDelayed({
            imm?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        }, 200)
    }

    /** Busca dentro de esta sección y filtra por su tipo. */
    private fun runSearch(query: String) {
        if (query.isBlank()) {
            loaded.clear()
            nextPage = 1
            loadNext()
            return
        }
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            // P1 + el resto de páginas activas (v3, LAT, TIO, Pluto), cada una filtrada por tipo.
            val results = coroutineScope {
                val p1 = async(Dispatchers.IO) {
                    runCatching { CatalogApi.search(query) }.getOrDefault(emptyList())
                }
                val others = SourceRegistry.searchable
                    .filter { it.id != SourceRegistry.PELISPLUS.id }
                    .map { source ->
                        async(Dispatchers.IO) {
                            runCatching {
                                if (source.id == SourceRegistry.PLUTO.id) {
                                    PlutoEngine.search(source, query)
                                } else if (source.id == "m2") {
                                    val m2 = M2BoxClient.search(query)
                                    android.util.Log.d("VMOXM2", "seccion: ${m2.size} resultados")
                                    m2
                                } else {
                                    HtmlSourceEngine.search(source, query)
                                }
                            }.getOrDefault(emptyList())
                        }
                    }
                p1.await() + others.awaitAll().flatten()
            }
            progress.visibility = View.GONE
            nextPage = null
            loaded.clear()
            val expected = normalizeKind(kind)
            var matches = results
                .filter { normalizeKind(it.kind) == expected }
                .distinctBy { it.title.lowercase() + "|" + it.pageUrl }
            // En Películas y Series no debe salir anime; en Animes sí, aunque la fuente
            // clasifique la película de anime como /pelicula/ (v3, Pluto).
            matches = when (kind) {
                "movie", "serie" -> matches.filter { !isAnime(it) }
                "anime" -> results
                    .filter { normalizeKind(it.kind) == "anime" || isAnime(it) }
                    .distinctBy { it.title.lowercase() + "|" + it.pageUrl }
                else -> matches
            }
            android.util.Log.d(
                "VMOXCat",
                "buscar «$query» en $kind: ${results.size} resultados, ${matches.size} coinciden (todas las páginas)"
            )
            loaded += matches
            selectedGenre = null
            refreshChips()
            adapter.submit(loaded)
        }
    }

    /** Normaliza el tipo: la API usa "movie"/"serie"/"anime" y la ficha "Película"/"Serie"/"Anime". */
    private fun normalizeKind(raw: String?): String {
        val value = raw.orEmpty().lowercase()
        return when {
            value.startsWith("movie") || value.startsWith("pel") -> "movie"
            value.startsWith("serie") -> "serie"
            value.startsWith("anime") || value.startsWith("anim") -> "anime"
            value.startsWith("dorama") -> "dorama"
            else -> "otro"
        }
    }

    /** Solo lo que corresponde a la sección: nada de mezclar películas con series. */
    private fun kindMatches(resultKind: String?, section: String): Boolean {
        val expected = when (section) {
            "movie" -> "movie"
            "serie" -> "serie"
            "anime" -> "anime"
            else -> "dorama"
        }
        return normalizeKind(resultKind) == expected
    }

    /** ¿Es anime? Se usa para no mezclar anime en Películas/Series. */
    private suspend fun isAnime(result: SearchResult): Boolean {
        if (result.genreSlugs.contains("anime")) return true
        if (ANIME_TITLE.containsMatchIn(result.title)) return true
        if (result.sourceId == "v3") return v3IsAnime(result.pageUrl)
        if (result.sourceId == "lat" || result.sourceId == "tio") return true
        return false
    }

    /** v3 marca sus fichas de anime con el género `genero=anime`. */
    private suspend fun v3IsAnime(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", SourceConfig.USER_AGENT)
                .build()
            v3Client.newCall(request).execute().use { response ->
                response.body?.string().orEmpty().contains("genero=anime", ignoreCase = true)
            }
        }.getOrDefault(false)
    }

    private fun loadGenres() {
        if (kind == "dorama") {
            chipsData.clear()
            chipsData.addAll(DORAMA_GENRES.map { it.second to it.first })
            refreshChips()
            return
        }
        lifecycleScope.launch {
            val genres = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.genres(kind) }.getOrDefault(emptyList())
            }
            if (genres.isEmpty()) return@launch
            chipsData.clear()
            chipsData.addAll(genres)
            refreshChips()
        }
    }

    private fun addChip(label: String, slug: String?) {
        val chip = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(
                ContextCompat.getColor(
                    this@CatalogActivity,
                    if (selectedGenre == slug) R.color.on_accent else R.color.text_primary
                )
            )
            setBackgroundColor(
                ContextCompat.getColor(
                    this@CatalogActivity,
                    if (selectedGenre == slug) R.color.accent else R.color.panel_high
                )
            )
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { selectGenre(slug) }
        }
        chipsContainer.addView(chip, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8) })
    }

    private fun refreshChips() {
        chipsContainer.removeAllViews()
        addChip("Todos", null)
        chipsData.forEach { (slug, name) -> addChip(name, slug) }
    }

    private fun selectGenre(slug: String?) {
        selectedGenre = slug
        refreshChips()
        if (slug == null) {
            loaded.clear()
            nextPage = 1
            adapter.submit(emptyList())
            loadNext()
            return
        }
        // P1 usa su taxonomía real; M2 se filtra por los géneros que trae cada ficha.
        loaded.clear()
        adapter.submit(emptyList())
        nextPage = null
        genrePage = 1
        genreHasMore = true
        doramaPage = 1
        doramaHasMore = true
        if (kind == "dorama") {
            loadM2Genre(slug)
        } else {
            loadGenreCombined(slug)
        }
    }

    /** Primera página de un género: P1 y M2 intercalados según el orden de cada fuente. */
    private fun loadGenreCombined(slug: String) {
        val m2Genre = M2_GENRE_MAP[slug] ?: slug.trim().lowercase()
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val p1Page = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.byGenre(slug, 1) }.getOrNull()
            }
            val p1Items = p1Page?.items?.filter { kindMatches(it.kind, kind) }.orEmpty()
            genrePage = 2
            genreHasMore = p1Page?.nextPage != null
            val m2 = ArrayList<SearchResult>()
            var page = 1
            while (m2.size < 40 && page <= 8) {
                val items = withContext(Dispatchers.IO) {
                    runCatching { M2BoxClient.category(m2Category(kind), page) }.getOrDefault(emptyList())
                }
                if (items.isEmpty()) break
                m2 += items.filter { it.genreSlugs.contains(m2Genre) }
                page += 1
            }
            val m2Items = if (kind == "movie" || kind == "serie") {
                m2.filter { !it.genreSlugs.contains("anime") && !ANIME_TITLE.containsMatchIn(it.title) }
            } else {
                m2
            }
            loaded.clear()
            loaded += interleave(p1Items, m2Items)
            adapter.submit(loaded)
            progress.visibility = View.GONE
            android.util.Log.d("VMOXCat", "género $slug: P1=${p1Items.size} M2=${m2Items.size}")
        }
    }

    /** Filtra la categoría de M2Box por género (sus géneros vienen en inglés). */
    private fun loadM2Genre(slug: String) {
        val m2Genre = M2_GENRE_MAP[slug] ?: slug.trim().lowercase()
        lifecycleScope.launch {
            val collected = ArrayList<SearchResult>()
            var page = 1
            while (collected.size < 40 && page <= 8) {
                val items = withContext(Dispatchers.IO) {
                    runCatching { M2BoxClient.category(m2Category(kind), page) }
                        .getOrDefault(emptyList())
                }
                if (items.isEmpty()) break
                collected += items.filter { it.genreSlugs.contains(m2Genre) }
                page += 1
            }
            // En Películas/Series no se cuelan películas de anime (M2 las etiqueta como Anime).
            val filtered = if (kind == "movie" || kind == "serie") {
                collected.filter { item ->
                    !item.genreSlugs.contains("anime") && !ANIME_TITLE.containsMatchIn(item.title)
                }
            } else {
                collected
            }
            android.util.Log.d("VMOXCat", "M2 género $slug($m2Genre): ${filtered.size}/${collected.size}")
            loaded += filtered
            adapter.submit(loaded)
        }
    }

    /** Carga la siguiente página del género elegido (taxonomía real de P1). */
    /** Doramas: catálogo k-drama de M2Box (paginado). */
    private fun loadDoramaNext() {
        if (loading || !doramaHasMore) return
        loading = true
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching { M2BoxClient.category("k-drama", doramaPage) }.getOrDefault(emptyList())
            }
            loading = false
            progress.visibility = View.GONE
            loaded += items
            adapter.submit(loaded)
            doramaPage += 1
            doramaHasMore = items.isNotEmpty() && doramaPage <= 30
            if (loaded.isEmpty()) {
                chipsContainer.removeAllViews()
                chipsContainer.addView(TextView(this@CatalogActivity).apply {
                    text = "No se pudieron cargar los doramas."
                    setTextColor(ContextCompat.getColor(this@CatalogActivity, R.color.text_muted))
                    textSize = 12f
                })
            }
        }
    }

    private fun loadGenreNext() {
        val slug = selectedGenre ?: return
        if (genreLoading || !genreHasMore) return
        genreLoading = true
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val catalogPage = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.byGenre(slug, genrePage) }.getOrNull()
            }
            genreLoading = false
            progress.visibility = View.GONE
            android.util.Log.d("VMOXCat", "género $slug p$genrePage -> ${catalogPage?.items?.size} items")
            if (catalogPage == null) return@launch
            loaded += catalogPage.items.filter { kindMatches(it.kind, kind) }
            adapter.submit(loaded)
            genreHasMore = catalogPage.nextPage != null
            if (catalogPage.nextPage != null) genrePage += 1
        }
    }

    private fun loadNext() {
        if (kind == "dorama") {
            // Los doramas vienen del catálogo k-drama de M2Box.
            loadDoramaNext()
            return
        }
        if (loading) return
        val page = nextPage ?: return
        loading = true
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            // Se combina el catálogo de P1 con la categoría equivalente de M2Box.
            val catalogPage = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.list(kind, page) }.getOrNull()
            }
            val m2Items = withContext(Dispatchers.IO) {
                runCatching { M2BoxClient.category(m2Category(kind), page) }.getOrDefault(emptyList())
            }
            loading = false
            progress.visibility = View.GONE
            val p1Items = catalogPage?.items?.filter { kindMatches(it.kind, kind) }.orEmpty()
            val m2Filtered = m2Items
                .filter { kindMatches(it.kind, kind) }
                .filter {
                    kind != "movie" && kind != "serie" ||
                        (!it.genreSlugs.contains("anime") && !ANIME_TITLE.containsMatchIn(it.title))
                }
            loaded += interleave(p1Items, m2Filtered)
            adapter.submit(loaded)
            nextPage = catalogPage?.nextPage
                ?: if (m2Items.isNotEmpty() && page < 30) page + 1 else null
        }
    }

    /** Mezcla dos listas respetando el orden interno de cada fuente. */
    private fun <T> interleave(first: List<T>, second: List<T>): List<T> {
        val out = ArrayList<T>(first.size + second.size)
        var i = 0
        var j = 0
        while (i < first.size || j < second.size) {
            if (i < first.size) out += first[i++]
            if (j < second.size) out += second[j++]
        }
        return out
    }

    /** Categoría de M2Box equivalente a cada sección. */
    private fun m2Category(section: String): String = when (section) {
        "movie" -> "movies"
        "anime" -> "animation"
        "dorama" -> "k-drama"
        else -> "tv-series"
    }

    private fun applyFilter() {
        val genre = selectedGenre
        adapter.submit(if (genre == null) loaded else loaded.filter { it.genreSlugs.contains(genre) })
    }

    private fun openDetail(result: SearchResult) {
        startActivity(
            Intent(this, DetailActivity::class.java)
                .putExtra(DetailActivity.EXTRA_PAGE_URL, result.pageUrl)
                .putExtra(DetailActivity.EXTRA_TITLE, result.title)
                .putExtra(DetailActivity.EXTRA_POSTER, result.posterUrl.orEmpty())
                .putExtra(DetailActivity.EXTRA_SOURCE_ID, result.sourceId.orEmpty())
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        /** Géneros de las fichas M2 (inglés) y su equivalente en los chips de P1 (español). */
        private val M2_GENRE_MAP = mapOf(
            "accion" to "action", "drama" to "drama", "comedia" to "comedy",
            "suspense" to "thriller", "terror" to "horror", "romance" to "romance",
            "crimen" to "crime", "misterio" to "mystery", "fantasia" to "fantasy",
            "aventura" to "adventure", "familia" to "family", "guerra" to "war",
            "belica" to "war", "western" to "western", "animacion" to "animation",
            "documental" to "documentary", "historia" to "history", "musica" to "music",
            "ciencia-ficcion" to "sci-fi"
        )

        /** Chips que se muestran en la sección Doramas (categoría k-drama de M2). */
        private val DORAMA_GENRES = listOf(
            "Drama" to "drama", "Romance" to "romance", "Comedia" to "comedy",
            "Thriller" to "thriller", "Misterio" to "mystery", "Crimen" to "crime",
            "Fantasía" to "fantasy", "Acción" to "action", "Familiar" to "family",
            "Histórico" to "history", "Médico" to "medical", "Escolar" to "school"
        )
        /** Franquicias de anime habituales (v3 y Pluto las sirven como "película"). */
        private val ANIME_TITLE = Regex(
            "naruto|boruto|shippuden|dragon ball|one piece|pok[eé]mon|bleach|inuyasha|" +
                "sailor moon|demon slayer|kimetsu|attack on titan|shingeki|jujutsu|boku no hero|" +
                "my hero academia|sword art online|evangelion|fullmetal|ghibli|anime|" +
                "caballeros del zodiaco|saint seiya|digimon|yu-?gi-?oh|hunter x hunter|" +
                "tokyo ghoul|death note|chainsaw man|solo leveling|doraemon|shin-chan|" +
                "detective conan|black clover|fairy tail|captain tsubasa|oliver y benji|" +
                "samurai x|rurouni kenshin",
            RegexOption.IGNORE_CASE
        )

        const val EXTRA_KIND = "com.appsmarttechnology.vmoxplay.CATALOG_KIND"
        const val EXTRA_TITLE = "com.appsmarttechnology.vmoxplay.CATALOG_TITLE"
    }
}
