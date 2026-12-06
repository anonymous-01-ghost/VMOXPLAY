package com.appsmarttechnology.vmoxplay

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.ui.MovieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Galería de una sección (Películas, Series, Doramas o Animes). */
class CatalogActivity : AppCompatActivity() {

    private var kind: String = "movie"
    private var nextPage: Int? = 1
    private var loading = false
    private lateinit var adapter: MovieAdapter
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_catalog)

        kind = intent.getStringExtra(EXTRA_KIND) ?: "movie"
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Catálogo"

        findViewById<TextView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtCatalogTitle).text = title
        progress = findViewById(R.id.progressCatalog)

        val recycler = findViewById<RecyclerView>(R.id.recyclerCatalog)
        recycler.layoutManager = GridLayoutManager(this, 3)
        adapter = MovieAdapter(::openDetail)
        recycler.adapter = adapter

        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val lm = rv.layoutManager as? GridLayoutManager ?: return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 6) loadNext()
            }
        })

        BottomBar.bind(this, kind)

        loadNext()
    }

    private fun loadNext() {
        if (loading) return
        val page = nextPage ?: return
        loading = true
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val catalogPage = withContext(Dispatchers.IO) {
                runCatching { CatalogApi.list(kind, page) }.getOrNull()
            }
            loading = false
            progress.visibility = View.GONE
            if (catalogPage == null) return@launch
            if (page == 1) adapter.submit(catalogPage.items) else adapter.append(catalogPage.items)
            nextPage = catalogPage.nextPage
        }
    }

    private fun openDetail(result: SearchResult) {
        startActivity(
            Intent(this, DetailActivity::class.java)
                .putExtra(DetailActivity.EXTRA_PAGE_URL, result.pageUrl)
                .putExtra(DetailActivity.EXTRA_TITLE, result.title)
                .putExtra(DetailActivity.EXTRA_POSTER, result.posterUrl.orEmpty())
        )
    }


    companion object {
        const val EXTRA_KIND = "com.appsmarttechnology.vmoxplay.CATALOG_KIND"
        const val EXTRA_TITLE = "com.appsmarttechnology.vmoxplay.CATALOG_TITLE"
    }
}
