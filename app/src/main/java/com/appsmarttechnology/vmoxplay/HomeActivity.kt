package com.appsmarttechnology.vmoxplay

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import com.appsmarttechnology.vmoxplay.data.catalog.M2BoxClient
import com.appsmarttechnology.vmoxplay.data.SearchResult
import com.appsmarttechnology.vmoxplay.ui.MovieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pantalla de inicio: secciones con dos filas de carrusel y botón "Ver más". */
class HomeActivity : AppCompatActivity() {

    private data class Section(val kind: String, val title: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        findViewById<TextView>(R.id.btnProfile).setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        BottomBar.bind(this, "home")

        val homeSearch = findViewById<android.widget.EditText>(R.id.homeSearch)
        findViewById<TextView>(R.id.btnHomeSearch).setOnClickListener {
            val query = homeSearch.text.toString().trim()
            homeSearch.clearFocus()
            val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(homeSearch.windowToken, 0)
            if (query.isBlank()) return@setOnClickListener
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_QUERY, query)
            )
        }

        val container = findViewById<LinearLayout>(R.id.sectionsContainer)
        val sections = listOf(
            Section("movie", "Películas"),
            Section("serie", "Series"),
            Section("dorama", "Doramas"),
            Section("anime", "Animes")
        )

        sections.forEach { section ->
            val row = layoutInflater.inflate(R.layout.item_home_section, container, false)
            row.findViewById<TextView>(R.id.txtSectionTitle).text = section.title
            row.findViewById<TextView>(R.id.btnSeeMore).setOnClickListener {
                startActivity(
                    Intent(this, CatalogActivity::class.java)
                        .putExtra(CatalogActivity.EXTRA_KIND, section.kind)
                        .putExtra(CatalogActivity.EXTRA_TITLE, section.title)
                )
            }
            container.addView(row)

            val row1 = row.findViewById<RecyclerView>(R.id.recyclerRow1)
            val row2 = row.findViewById<RecyclerView>(R.id.recyclerRow2)
            val adapter1 = MovieAdapter(::openDetail)
            val adapter2 = MovieAdapter(::openDetail)
            row1.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            row2.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            row1.adapter = adapter1
            row2.adapter = adapter2

            lifecycleScope.launch {
                val items = withContext(Dispatchers.IO) {
                    if (section.kind == "dorama") {
                        runCatching { M2BoxClient.category("k-drama", 1) }.getOrDefault(emptyList())
                    } else {
                        runCatching { CatalogApi.list(section.kind, 1) }.getOrNull()?.items ?: emptyList()
                    }
                }
                adapter1.submit(items.take(10))
                adapter2.submit(items.drop(10).take(10))
            }
        }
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
}
