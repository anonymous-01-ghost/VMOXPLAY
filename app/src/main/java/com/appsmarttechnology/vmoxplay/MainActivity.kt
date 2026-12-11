package com.appsmarttechnology.vmoxplay

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.CatalogPage
import com.appsmarttechnology.vmoxplay.data.DomSearchEngine
import com.appsmarttechnology.vmoxplay.data.DownloadStore
import com.appsmarttechnology.vmoxplay.data.FavoritesStore
import com.appsmarttechnology.vmoxplay.data.HistoryEntry
import com.appsmarttechnology.vmoxplay.data.HistoryStore
import com.appsmarttechnology.vmoxplay.data.HttpSearchEngine
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.data.catalog.CatalogDb
import com.appsmarttechnology.vmoxplay.data.catalog.CatalogIndexer
import com.appsmarttechnology.vmoxplay.data.catalog.HtmlSourceEngine
import com.appsmarttechnology.vmoxplay.data.catalog.M2BoxClient
import com.appsmarttechnology.vmoxplay.data.catalog.IndexedTitle
import com.appsmarttechnology.vmoxplay.data.catalog.PlutoEngine
import com.appsmarttechnology.vmoxplay.data.catalog.Source
import com.appsmarttechnology.vmoxplay.data.catalog.SourceKind
import com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry
import com.appsmarttechnology.vmoxplay.data.catalog.WebSourceEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.appsmarttechnology.vmoxplay.ui.DownloadAdapter
import com.appsmarttechnology.vmoxplay.ui.HistoryAdapter
import com.appsmarttechnology.vmoxplay.ui.MovieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Portada con tres secciones: Películas, Series y Mi lista (continuar viendo + favoritos).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MainActivity : AppCompatActivity() {

    private enum class Tab { MOVIES, SERIES, DOWNLOADS, MY_LIST }

    private lateinit var inputQuery: EditText
    private lateinit var searchRow: View
    private lateinit var recyclerMovies: RecyclerView
    private lateinit var recyclerHistory: RecyclerView
    private lateinit var historySection: View
    private lateinit var progressSearch: ProgressBar
    private lateinit var txtStatus: TextView
    private lateinit var txtEmpty: TextView
    private lateinit var tabMovies: TextView
    private lateinit var tabSeries: TextView
    private lateinit var tabDownloads: TextView
    private lateinit var tabMyList: TextView
    private lateinit var recyclerDownloads: RecyclerView
    private lateinit var btnRefreshCatalog: TextView
    private lateinit var catalogDb: CatalogDb
    private lateinit var searchWebView: WebView

    private lateinit var adapter: MovieAdapter
    private lateinit var historyAdapter: HistoryAdapter
    private lateinit var downloadAdapter: DownloadAdapter
    private lateinit var historyStore: HistoryStore
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var domEngine: DomSearchEngine
    private var catalogStatus: String = ""

    private val downloadHandler = Handler(Looper.getMainLooper())
    private val downloadPoll = object : Runnable {
        override fun run() {
            refreshDownloads()
            downloadHandler.postDelayed(this, 1_000)
        }
    }

    private var currentTab = Tab.MOVIES
    private var searchJob: Job? = null
    private var loadJob: Job? = null
    private var nextPage: Int? = null
    private var isLoading = false
    private var isSearching = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        inputQuery = findViewById(R.id.inputQuery)
        searchRow = findViewById(R.id.searchRow)
        recyclerMovies = findViewById(R.id.recyclerMovies)
        recyclerHistory = findViewById(R.id.recyclerHistory)
        historySection = findViewById(R.id.historySection)
        progressSearch = findViewById(R.id.progressSearch)
        txtStatus = findViewById(R.id.txtStatus)
        txtEmpty = findViewById(R.id.txtEmpty)
        tabMovies = findViewById(R.id.tabMovies)
        tabSeries = findViewById(R.id.tabSeries)
        tabDownloads = findViewById(R.id.tabDownloads)
        tabMyList = findViewById(R.id.tabMyList)
        recyclerDownloads = findViewById(R.id.recyclerDownloads)
        searchWebView = findViewById(R.id.searchWebView)

        historyStore = HistoryStore(this)
        favoritesStore = FavoritesStore(this)
        catalogDb = CatalogDb(this)

        adapter = MovieAdapter(::openDetail)
        recyclerMovies.layoutManager = GridLayoutManager(this, 3)
        recyclerMovies.adapter = adapter

        historyAdapter = HistoryAdapter(::openHistoryEntry)
        recyclerHistory.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recyclerHistory.adapter = historyAdapter

        downloadAdapter = DownloadAdapter(::openDownload, ::deleteDownload)
        recyclerDownloads.layoutManager = LinearLayoutManager(this)
        recyclerDownloads.adapter = downloadAdapter

        domEngine = DomSearchEngine(searchWebView).apply { configure() }

        findViewById<Button>(R.id.btnSearch).setOnClickListener { startSearch() }
        btnRefreshCatalog = findViewById(R.id.btnRefreshCatalog)
        btnRefreshCatalog.setOnClickListener {
            if (CatalogIndexer.isIndexing) {
                toast("El catálogo ya se está actualizando")
                return@setOnClickListener
            }
            txtStatus.text = "Actualizando catálogo local…"
            lifecycleScope.launch {
                CatalogIndexer.reindex(this@MainActivity) { status ->
                    runOnUiThread {
                        catalogStatus = status
                        if (currentTab == Tab.MY_LIST) txtStatus.text = status
                    }
                }
                runOnUiThread { loadMyList() }
            }
        }
        inputQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                startSearch()
                true
            } else {
                false
            }
        }

        recyclerMovies.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || isSearching || isLoading) return
                if (!recyclerView.canScrollVertically(1)) loadNextPage()
            }
        })

        tabMovies.setOnClickListener { selectTab(Tab.MOVIES) }
        tabSeries.setOnClickListener { selectTab(Tab.SERIES) }
        tabDownloads.setOnClickListener { selectTab(Tab.DOWNLOADS) }
        tabMyList.setOnClickListener { selectTab(Tab.MY_LIST) }

        selectTab(Tab.MOVIES)
        applyTabExtra(intent)

        val initialQuery = intent.getStringExtra(EXTRA_QUERY)
        if (!initialQuery.isNullOrBlank()) {
            inputQuery.setText(initialQuery)
            startSearch()
        }

        // Indexado del catálogo en segundo plano (reanudable entre arranques).
        lifecycleScope.launch {
            CatalogIndexer.ensureIndexed(this@MainActivity) { status ->
                runOnUiThread {
                    catalogStatus = status
                    if (currentTab == Tab.MY_LIST) txtStatus.text = status
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        when (currentTab) {
            Tab.MY_LIST -> loadMyList()
            Tab.DOWNLOADS -> loadDownloads()
            else -> Unit
        }
    }

    override fun onPause() {
        super.onPause()
        downloadHandler.removeCallbacks(downloadPoll)
    }

    // ---------------------------------------------------------------- Pestañas

    private fun selectTab(tab: Tab) {
        if (searchJob?.isActive == true) searchJob?.cancel()
        if (loadJob?.isActive == true) loadJob?.cancel()
        downloadHandler.removeCallbacks(downloadPoll)
        isLoading = false

        currentTab = tab
        isSearching = false
        nextPage = null
        inputQuery.setText("")
        inputQuery.clearFocus()
        hideKeyboard()

        tabMovies.setTextColor(color(if (tab == Tab.MOVIES) R.color.accent else R.color.text_muted))
        tabSeries.setTextColor(color(if (tab == Tab.SERIES) R.color.accent else R.color.text_muted))
        tabDownloads.setTextColor(color(if (tab == Tab.DOWNLOADS) R.color.accent else R.color.text_muted))
        tabMyList.setTextColor(color(if (tab == Tab.MY_LIST) R.color.accent else R.color.text_muted))

        searchRow.isVisible = tab == Tab.MOVIES || tab == Tab.SERIES
        historySection.isVisible = tab == Tab.MY_LIST
        btnRefreshCatalog.isVisible = tab == Tab.MY_LIST
        recyclerMovies.isVisible = tab != Tab.DOWNLOADS
        recyclerDownloads.isVisible = tab == Tab.DOWNLOADS
        progressSearch.isVisible = false
        txtEmpty.isVisible = false
        adapter.submit(emptyList())

        when (tab) {
            Tab.MOVIES -> {
                txtStatus.text = getString(R.string.catalog_movies)
                loadCatalog("movie", reset = true)
            }

            Tab.SERIES -> {
                txtStatus.text = getString(R.string.catalog_series)
                loadCatalog("serie", reset = true)
            }

            Tab.DOWNLOADS -> loadDownloads()
            Tab.MY_LIST -> loadMyList()
        }
    }

    // ---------------------------------------------------------------- Descargas

    private fun loadDownloads() {
        DownloadStore.resume(this)
        refreshDownloads()
        downloadHandler.removeCallbacks(downloadPoll)
        downloadHandler.postDelayed(downloadPoll, 1_000)
    }

    private fun refreshDownloads() {
        if (currentTab != Tab.DOWNLOADS) return
        val entries = DownloadStore.entries(this)
        downloadAdapter.submit(entries)

        val completed = entries.count { it.isCompleted }
        val active = entries.count { it.isActive }
        txtStatus.text = when {
            entries.isEmpty() -> "Sin descargas todavía"
            active > 0 -> "$completed descargadas · $active en curso"
            else -> "$completed descargas disponibles sin conexión"
        }

        if (entries.isEmpty()) {
            showEmpty("Descarga un vídeo desde el reproductor con el botón ⤓ y aparecerá aquí.")
        } else {
            txtEmpty.isVisible = false
        }
    }

    private fun openDownload(entry: DownloadStore.Entry) {
        if (!entry.isCompleted) {
            if (entry.isFailed) {
                retryDownload(entry)
            } else {
                toast("La descarga todavía no ha terminado.")
            }
            return
        }
        val intent = Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_PAGE_URL, entry.pageUrl.ifBlank { entry.url })
            .putExtra(PlayerActivity.EXTRA_HISTORY_KEY, entry.historyKey)
            .putExtra(PlayerActivity.EXTRA_TITLE, entry.title)
            .putExtra(PlayerActivity.EXTRA_SUBTITLE, entry.subtitle)
            .putExtra(PlayerActivity.EXTRA_POSTER, entry.poster)
            .putExtra(PlayerActivity.EXTRA_PLAYER_URL, entry.url)
        startActivity(intent)
    }

    private fun retryDownload(entry: DownloadStore.Entry) {
        DownloadStore.start(
            this,
            entry.url,
            entry.title,
            entry.subtitle,
            entry.poster,
            entry.pageUrl,
            entry.historyKey
        )
        toast("Reintentando descarga…")
        refreshDownloads()
    }

    private fun deleteDownload(entry: DownloadStore.Entry) {
        DownloadStore.remove(this, entry.id)
        toast("Descarga eliminada")
        refreshDownloads()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun loadCatalog(kind: String, reset: Boolean) {
        if (isLoading) return
        val page = if (reset) 1 else nextPage ?: return
        isLoading = true
        if (reset) {
            progressSearch.isVisible = true
            txtEmpty.isVisible = false
        }

        loadJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (kind == "serie") {
                        // La pestaña Series incluye series y también animes.
                        val series = CatalogApi.list("serie", page)
                        val anime = CatalogApi.list("anime", page)
                        CatalogPage(
                            series.items + anime.items,
                            series.nextPage,
                            series.totalPages
                        )
                    } else {
                        CatalogApi.list(kind, page)
                    }
                }.getOrNull()
            }
            isLoading = false
            progressSearch.isVisible = false

            if (result == null || result.items.isEmpty()) {
                if (reset) {
                    txtStatus.text = getString(R.string.catalog_error)
                    showEmpty("No hay contenido disponible ahora mismo.")
                }
                return@launch
            }

            if (reset) adapter.submit(result.items) else adapter.append(result.items)
            nextPage = result.nextPage
            txtStatus.text = if (kind == "movie") {
                "${adapter.itemCount} películas · desliza para ver más"
            } else {
                "${adapter.itemCount} series · desliza para ver más"
            }
        }
    }

    private fun loadNextPage() {
        if (currentTab == Tab.MY_LIST || isSearching) return
        val kind = if (currentTab == Tab.MOVIES) "movie" else "serie"
        if (nextPage == null) return
        loadCatalog(kind, reset = false)
    }

    private fun loadMyList() {
        val favorites = favoritesStore.all()
        adapter.submit(favorites.map { it.toSearchResult() })
        historyAdapter.submit(historyStore.recent(12))
        historySection.isVisible = historyAdapter.itemCount > 0

        val catalogTotal = runCatching { catalogDb.countTitles() }.getOrDefault(0)

        txtStatus.text = buildString {
            append(
                when {
                    favorites.isEmpty() && historyAdapter.itemCount == 0 ->
                        "Aún no tienes favoritos ni historial."

                    favorites.isEmpty() ->
                        "Sin favoritos todavía · ${historyAdapter.itemCount} en curso"

                    else ->
                        "${favorites.size} favoritos · ${historyAdapter.itemCount} en curso"
                }
            )
            if (catalogTotal > 0) append(" · catálogo: $catalogTotal títulos")
        }
        if (CatalogIndexer.isIndexing && catalogStatus.isNotBlank()) {
            txtStatus.text = catalogStatus
        }

        if (favorites.isEmpty()) {
            showEmpty("Marca títulos con la estrella de su ficha para tenerlos aquí.")
        } else {
            txtEmpty.isVisible = false
        }
    }

    // ---------------------------------------------------------------- Búsqueda

    private fun startSearch() {
        val raw = inputQuery.text.toString().trim()
        if (raw.isEmpty()) {
            txtStatus.text = getString(R.string.search_empty_query)
            return
        }

        if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            openDetail(SearchResult(title = "Enlace directo", pageUrl = raw, kind = "Enlace"))
            return
        }

        hideKeyboard()
        inputQuery.clearFocus()
        searchJob?.cancel()
        loadJob?.cancel()
        isLoading = false
        isSearching = true
        nextPage = null
        progressSearch.isVisible = true
        txtEmpty.isVisible = false
        txtStatus.text = getString(R.string.search_searching, raw)

        searchJob = lifecycleScope.launch {
            val wanted = if (currentTab == Tab.SERIES) "Serie" else "Película"

            // 1) Catálogo local: instantáneo y de todas las fuentes indexadas.
            val local = withContext(Dispatchers.IO) {
                runCatching { catalogDb.search(raw, 150) }.getOrDefault(emptyList())
            }.filter { matchesTab(it.kind, wanted) }

            var combined = local
            var usedLive = false

            // 2) Si el catálogo local no tiene suficientes resultados, buscar en vivo.
            if (local.size < MIN_LOCAL_RESULTS) {
                usedLive = true
                val apiResults = withContext(Dispatchers.IO) {
                    runCatching { CatalogApi.search(raw) }.getOrDefault(emptyList())
                }

                val htmlResults = if (apiResults.isEmpty()) {
                    withContext(Dispatchers.IO) {
                        runCatching { HttpSearchEngine.search(raw) }.getOrDefault(emptyList())
                    }
                } else {
                    emptyList()
                }

                val live = when {
                    apiResults.isNotEmpty() -> apiResults
                    htmlResults.isNotEmpty() -> htmlResults
                    else -> withContext(Dispatchers.Main) { domEngine.search(raw) }
                }

                // Etiquetar origen y guardar en el catálogo para próximas búsquedas.
                val tagged = live.map {
                    it.copy(
                        sourceId = SourceRegistry.PELISPLUS.id,
                        sourceLabel = SourceRegistry.PELISPLUS.label
                    )
                }
                if (tagged.isNotEmpty()) {
                    val indexed = tagged.map {
                        IndexedTitle(
                            sourceId = SourceRegistry.PELISPLUS.id,
                            title = it.title,
                            year = it.year,
                            kind = if (it.kind == "Serie" || it.kind == "Anime") "serie" else "movie",
                            url = it.pageUrl,
                            poster = it.posterUrl
                        )
                    }
                    withContext(Dispatchers.IO) { catalogDb.insertTitles(indexed) }
                }

                val seen = local.map { it.pageUrl }.toHashSet()
                combined = local + tagged.filter { seen.add(it.pageUrl) }
            }

            val filtered = combined.filter { matchesTab(it.kind, wanted) }

            progressSearch.isVisible = false
            adapter.submit(filtered)

            txtStatus.text = when {
                filtered.isEmpty() && combined.isNotEmpty() ->
                    "Sin resultados en ${if (wanted == "Serie") "Series" else "Películas"}."

                filtered.isEmpty() -> "Sin resultados para «$raw»."
                !usedLive -> "${filtered.size} resultados para «$raw» · catálogo local"
                else -> "${filtered.size} resultados para «$raw» · toca uno para ver la ficha."
            }
            if (filtered.isEmpty()) {
                showEmpty("Prueba con otro título o cambia de pestaña.")
            }

            // 3) Buscar también en las páginas v1…v9 (plataforma Next.js) vía WebView.
            if (currentTab == Tab.MOVIES || currentTab == Tab.SERIES) {
                searchExtraSources(raw, wanted)
            }
        }
    }

    /**
     * Busca en las páginas adicionales verificadas y va añadiendo resultados con su
     * etiqueta (v1, v2…). Las HTML se consultan en paralelo; las Next.js por WebView.
     */
    private suspend fun searchExtraSources(query: String, wanted: String) {
        val extra = SourceRegistry.searchable.filter { it.id != SourceRegistry.PELISPLUS.id }
        if (extra.isEmpty()) return
        var added = 0

        // 1) Páginas HTML (y Pluto por su API): rápidas y en paralelo.
        val htmlSources = extra.filter {
            it.kind == SourceKind.HTML && it.id != SourceRegistry.PLUTO.id && it.id != "m2"
        }
        val plutoSources = extra.filter { it.id == SourceRegistry.PLUTO.id }
        if (htmlSources.isNotEmpty() || plutoSources.isNotEmpty()) {
            txtStatus.text = "Buscando en otras páginas…"
            // Se guarda el resultado por fuente para reintentar con WebView las que
            // respondan vacío (algunas webs bloquean la petición directa).
            val perSource = LinkedHashMap<Source, List<SearchResult>>()
            val rawCounts = LinkedHashMap<Source, Int>()
            coroutineScope {
                val jobs = htmlSources.map { source ->
                    async {
                        val raw = runCatching { HtmlSourceEngine.search(source, query) }
                            .getOrDefault(emptyList())
                        rawCounts[source] = raw.size
                        perSource[source] = raw.filter { matchesTab(it.kind, wanted) }
                    }
                }
                val plutoJobs = plutoSources.map { source ->
                    async {
                        val results = runCatching { PlutoEngine.search(source, query) }
                            .getOrDefault(emptyList())
                            .filter { matchesTab(it.kind, wanted) }
                        perSource[source] = results
                    }
                }
                (jobs + plutoJobs).awaitAll()
            }
            val found = ArrayList<SearchResult>()
            perSource.forEach { (_, results) -> found += results }

            // Respaldo por WebView para las fuentes que no devolvieron nada.
            val failed = htmlSources.filter { (rawCounts[it] ?: 0) == 0 }
            if (failed.isNotEmpty()) {
                val engine = WebSourceEngine(searchWebView)
                for (source in failed) {
                    txtStatus.text = "Buscando en ${source.label}…"
                    val results = runCatching { engine.search(source, query) }
                        .getOrDefault(emptyList())
                        .filter { matchesTab(it.kind, wanted) }
                    android.util.Log.d("VMOXHtml", "${source.label} (WebView): ${results.size}")
                    if (results.isNotEmpty()) found += results
                }
            }

            android.util.Log.d(
                "VMOXHtml",
                "HTML: ${found.size} resultados de ${htmlSources.size} páginas"
            )
            if (found.isNotEmpty()) {
                added += found.size
                cacheTitles(found)
                adapter.append(found)
                txtStatus.text = "${adapter.itemCount} resultados · otras páginas incluidas"
            }
        }

        // 1c) M2Box: API propia con token de invitado (películas, series, anime, k-dramas).
        extra.firstOrNull { it.id == "m2" }?.let {
            txtStatus.text = "Buscando en M2Box…"
            val m2Results = runCatching { M2BoxClient.search(query) }
                .getOrDefault(emptyList())
                .filter { result -> matchesTab(result.kind, wanted) }
            android.util.Log.d("VMOXM2", "M2: ${m2Results.size} resultados para «$query»")
            if (m2Results.isNotEmpty()) {
                added += m2Results.size
                cacheTitles(m2Results)
                adapter.append(m2Results)
                txtStatus.text = "${adapter.itemCount} resultados · otras páginas incluidas"
            }
        }

        // 2) Páginas Next.js por WebView (secuencial, con límite).
        val webSources = extra.filter { it.kind == SourceKind.NEXTJS }
        if (webSources.isNotEmpty() && adapter.itemCount < 40) {
            val engine = WebSourceEngine(searchWebView)
            webSources.forEachIndexed { index, source ->
                if (adapter.itemCount >= 40) return@forEachIndexed
                txtStatus.text = "Buscando en ${source.label}… (${index + 1}/${webSources.size})"

                val results = runCatching { engine.search(source, query) }
                    .getOrDefault(emptyList())
                    .filter { matchesTab(it.kind, wanted) }

                android.util.Log.d("VMOXWeb", "${source.label}: ${results.size} resultados")

                if (results.isNotEmpty()) {
                    added += results.size
                    cacheTitles(results)
                    adapter.append(results)
                    txtStatus.text = "${adapter.itemCount} resultados · incluye ${source.label}"
                }
            }
        }

        txtStatus.text = when {
            added > 0 -> "${adapter.itemCount} resultados para «$query» · $added de otras páginas"
            else -> "${adapter.itemCount} resultados para «$query»"
        }
    }

    private suspend fun cacheTitles(items: List<SearchResult>) {
        withContext(Dispatchers.IO) {
            catalogDb.insertTitles(items.map {
                IndexedTitle(
                    sourceId = it.sourceId ?: SourceRegistry.PELISPLUS.id,
                    title = it.title,
                    year = it.year,
                    kind = if (it.kind == "Serie" || it.kind == "Anime") "serie" else "movie",
                    url = it.pageUrl,
                    poster = it.posterUrl
                )
            })
        }
    }

    /** En la pestaña Series se incluyen también los animes. */
    private fun matchesTab(kind: String, wanted: String): Boolean = kind == wanted

    private fun openDetail(result: SearchResult) {
        val sourceId = result.sourceId
        val source = SourceRegistry.byId(sourceId)
        if (source != null && source.kind == SourceKind.HTML) {
            // Misma estructura para TODAS las fuentes con ficha: ficha -> reproductor.
            if (source.id != SourceRegistry.PLUTO.id) {
                val detail = Intent(this, DetailActivity::class.java)
                    .putExtra(DetailActivity.EXTRA_PAGE_URL, result.pageUrl)
                    .putExtra(DetailActivity.EXTRA_TITLE, result.title)
                    .putExtra(DetailActivity.EXTRA_POSTER, result.posterUrl.orEmpty())
                    .putExtra(DetailActivity.EXTRA_SOURCE_ID, source.id)
                startActivity(detail)
                return
            }
            // Pluto: su player necesita interacción en su web, se abre en el reproductor-web.
            val intent = Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_PAGE_URL, result.pageUrl)
                .putExtra(PlayerActivity.EXTRA_TITLE, result.title)
                .putExtra(PlayerActivity.EXTRA_POSTER, result.posterUrl.orEmpty())
                .putExtra(PlayerActivity.EXTRA_SOURCE_ID, source.id)
            startActivity(intent)
            return
        }

        if (sourceId != null && sourceId != SourceRegistry.PELISPLUS.id) {
            // Cualquier otra fuente sin soporte: se abre en el navegador.
            val browser = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(result.pageUrl))
            runCatching { startActivity(browser) }
            return
        }

        val intent = Intent(this, DetailActivity::class.java)
            .putExtra(DetailActivity.EXTRA_PAGE_URL, result.pageUrl)
            .putExtra(DetailActivity.EXTRA_TITLE, result.title)
            .putExtra(DetailActivity.EXTRA_POSTER, result.posterUrl.orEmpty())
        startActivity(intent)
    }

    private fun openHistoryEntry(entry: HistoryEntry) {
        val intent = Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_PAGE_URL, entry.pageUrl)
            .putExtra(PlayerActivity.EXTRA_HISTORY_KEY, entry.key)
            .putExtra(PlayerActivity.EXTRA_TITLE, entry.title)
            .putExtra(PlayerActivity.EXTRA_SUBTITLE, entry.subtitle.orEmpty())
            .putExtra(PlayerActivity.EXTRA_POSTER, entry.posterUrl.orEmpty())
            .putExtra(PlayerActivity.EXTRA_PLAYER_URL, entry.playerUrl.orEmpty())
        startActivity(intent)
    }

    // ---------------------------------------------------------------- Utilidades

    private fun showEmpty(message: String) {
        txtEmpty.text = message
        txtEmpty.isVisible = true
    }

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)

    private fun hideKeyboard() {
        runCatching {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(inputQuery.windowToken, 0)
        }
    }

    override fun onDestroy() {
        searchJob?.cancel()
        loadJob?.cancel()
        if (::domEngine.isInitialized) domEngine.release()
        if (::searchWebView.isInitialized) {
            runCatching {
                searchWebView.loadUrl("about:blank")
                searchWebView.stopLoading()
                searchWebView.destroy()
            }
        }
        super.onDestroy()
    }

    companion object {
        /** Si el catálogo local da menos resultados que esto, se busca también en vivo. */
        const val MIN_LOCAL_RESULTS = 8
        const val EXTRA_TAB = "com.appsmarttechnology.vmoxplay.TAB"
        const val EXTRA_QUERY = "com.appsmarttechnology.vmoxplay.QUERY"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyTabExtra(intent)
    }

    private fun applyTabExtra(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_TAB)) {
            "downloads" -> selectTab(Tab.DOWNLOADS)
            "mylist" -> selectTab(Tab.MY_LIST)
        }
    }
}
