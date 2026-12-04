package com.appsmarttechnology.vmoxplay

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.DomSearchEngine
import com.appsmarttechnology.vmoxplay.data.HistoryEntry
import com.appsmarttechnology.vmoxplay.data.HistoryStore
import com.appsmarttechnology.vmoxplay.data.HttpSearchEngine
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.ui.HistoryAdapter
import com.appsmarttechnology.vmoxplay.ui.MovieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pantalla 1: el buscador y la sección "Continuar viendo".
 */
class MainActivity : AppCompatActivity() {

    private lateinit var inputQuery: EditText
    private lateinit var recyclerMovies: RecyclerView
    private lateinit var recyclerHistory: RecyclerView
    private lateinit var historySection: View
    private lateinit var progressSearch: ProgressBar
    private lateinit var txtStatus: TextView
    private lateinit var searchWebView: WebView

    private lateinit var adapter: MovieAdapter
    private lateinit var historyAdapter: HistoryAdapter
    private lateinit var historyStore: HistoryStore
    private lateinit var domEngine: DomSearchEngine
    private var searchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        inputQuery = findViewById(R.id.inputQuery)
        recyclerMovies = findViewById(R.id.recyclerMovies)
        recyclerHistory = findViewById(R.id.recyclerHistory)
        historySection = findViewById(R.id.historySection)
        progressSearch = findViewById(R.id.progressSearch)
        txtStatus = findViewById(R.id.txtStatus)
        searchWebView = findViewById(R.id.searchWebView)

        historyStore = HistoryStore(this)

        adapter = MovieAdapter(::openDetail)
        recyclerMovies.layoutManager = GridLayoutManager(this, 3)
        recyclerMovies.adapter = adapter
        recyclerMovies.setHasFixedSize(true)

        historyAdapter = HistoryAdapter(::openHistoryEntry)
        recyclerHistory.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recyclerHistory.adapter = historyAdapter

        domEngine = DomSearchEngine(searchWebView).apply { configure() }

        findViewById<Button>(R.id.btnSearch).setOnClickListener { startSearch() }
        inputQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                startSearch()
                true
            } else {
                false
            }
        }

        showStatus("Escribe un título o pega la URL de una ficha para abrirla directamente.")
    }

    override fun onResume() {
        super.onResume()
        refreshHistory()
    }

    private fun refreshHistory() {
        val entries = historyStore.recent(12)
        historyAdapter.submit(entries)
        updateHistoryVisibility()
    }

    private fun updateHistoryVisibility() {
        val hasHistory = historyAdapter.itemCount > 0
        val hasResults = !adapter.isEmpty()
        historySection.visibility = if (hasHistory && !hasResults) View.VISIBLE else View.GONE
    }

    private fun startSearch() {
        val raw = inputQuery.text.toString().trim()
        if (raw.isEmpty()) {
            showStatus("Escribe el nombre de una película o serie.")
            return
        }

        if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            openDetail(SearchResult(title = "Enlace directo", pageUrl = raw, kind = "Enlace"))
            return
        }

        hideKeyboard()
        inputQuery.clearFocus()
        searchJob?.cancel()
        historySection.visibility = View.GONE

        progressSearch.visibility = View.VISIBLE
        showStatus("Buscando «$raw»…")

        searchJob = lifecycleScope.launch {
            // 1) API REST del sitio: rápida y fiable.
            val apiResults = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.search(raw) }.getOrDefault(emptyList())
            }

            // 2) HTML + Jsoup, por si el sitio cambia a renderizado en servidor.
            val htmlResults = if (apiResults.isEmpty()) {
                withContext(Dispatchers.IO) {
                    runCatching { HttpSearchEngine.search(raw) }.getOrDefault(emptyList())
                }
            } else {
                emptyList()
            }

            // 3) Último recurso: WebView + DOM.
            val results = when {
                apiResults.isNotEmpty() -> apiResults
                htmlResults.isNotEmpty() -> htmlResults
                else -> withContext(Dispatchers.Main) { domEngine.search(raw) }
            }

            progressSearch.visibility = View.GONE
            adapter.submit(results)
            updateHistoryVisibility()

            if (results.isEmpty()) {
                showStatus("Sin resultados para «$raw». Prueba otro título o pega la URL de la ficha.")
            } else {
                showStatus("${results.size} resultados para «$raw» · toca uno para ver la ficha.")
            }
        }
    }

    private fun openDetail(result: SearchResult) {
        val intent = Intent(this, DetailActivity::class.java)
            .putExtra(DetailActivity.EXTRA_PAGE_URL, result.pageUrl)
            .putExtra(DetailActivity.EXTRA_TITLE, result.title)
            .putExtra(DetailActivity.EXTRA_POSTER, result.posterUrl.orEmpty())
        startActivity(intent)
    }

    private fun openHistoryEntry(entry: HistoryEntry) {
        // El reproductor resuelve el enlace si no lo tenemos guardado (películas).
        val intent = Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_PAGE_URL, entry.pageUrl)
            .putExtra(PlayerActivity.EXTRA_HISTORY_KEY, entry.key)
            .putExtra(PlayerActivity.EXTRA_TITLE, entry.title)
            .putExtra(PlayerActivity.EXTRA_SUBTITLE, entry.subtitle.orEmpty())
            .putExtra(PlayerActivity.EXTRA_POSTER, entry.posterUrl.orEmpty())
            .putExtra(PlayerActivity.EXTRA_PLAYER_URL, entry.playerUrl.orEmpty())
        startActivity(intent)
    }

    private fun showStatus(message: String) {
        txtStatus.text = message
    }

    private fun hideKeyboard() {
        runCatching {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(inputQuery.windowToken, 0)
        }
    }

    override fun onDestroy() {
        searchJob?.cancel()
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
}
