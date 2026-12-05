package com.appsmarttechnology.vmoxplay.data.catalog

import android.content.Context
import android.util.Log
import com.appsmarttechnology.vmoxplay.data.CatalogApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Llena el catálogo local (SQLite) desde la fuente principal.
 *
 * Es reanudable: guarda la última página indexada por tipo, así que si se cierra la
 * app continúa donde se quedó. Va despacio (una petición cada ~150 ms) para no
 * castigar al servidor.
 */
object CatalogIndexer {

    private val mutex = Mutex()

    private const val TAG = "VMOXCatalog"

    @Volatile
    var isIndexing: Boolean = false
        private set

    suspend fun ensureIndexed(context: Context, onStatus: (String) -> Unit = {}) {
        if (isIndexing) return
        mutex.withLock {
            val db = CatalogDb(context)
            withContext(Dispatchers.IO) { db.upsertSources(SourceRegistry.all) }
            val source = SourceRegistry.PELISPLUS

            for (kind in listOf("movie", "serie")) {
                val state = withContext(Dispatchers.IO) { db.getState(source.id, kind) }
                if (state.done) continue
                indexKind(db, source, kind, state, onStatus)
            }
        }
    }

    /** Reindexa una fuente desde cero (botón "actualizar catálogo"). */
    suspend fun reindex(context: Context, onStatus: (String) -> Unit = {}) {
        val db = CatalogDb(context)
        val source = SourceRegistry.PELISPLUS
        for (kind in listOf("movie", "serie")) {
            withContext(Dispatchers.IO) { db.setState(source.id, kind, 1, 0, false) }
            indexKind(db, source, kind, IndexState(source.id, kind, 1, 0, false, 0), onStatus)
        }
    }

    private suspend fun indexKind(
        db: CatalogDb,
        source: Source,
        kind: String,
        initial: IndexState,
        onStatus: (String) -> Unit
    ) {        isIndexing = true
        try {
            var page = if (initial.nextPage <= 0) 1 else initial.nextPage
            var totalPages = initial.totalPages

            while (true) {
                val result = withContext(Dispatchers.IO) {
                    runCatching { CatalogApi.list(kind, page) }.getOrNull()
                } ?: run {
                    onStatus("Catálogo: sin conexión (se reanudará después)")
                    return
                }

                val items = result.items.map {
                    IndexedTitle(
                        sourceId = source.id,
                        title = it.title,
                        year = it.year,
                        kind = kind,
                        url = it.pageUrl,
                        poster = it.posterUrl
                    )
                }
                withContext(Dispatchers.IO) { db.insertTitles(items) }

                if (result.totalPages > 0) totalPages = result.totalPages
                val next = result.nextPage
                val done = next == null
                withContext(Dispatchers.IO) {
                    db.setState(source.id, kind, next ?: page, totalPages, done)
                }

                val total = withContext(Dispatchers.IO) { db.countTitles(source.id) }
                val tipo = if (kind == "movie") "películas" else "series"
                Log.d(TAG, "Indexado: $tipo página $page/$totalPages · $total títulos")
                onStatus("Catálogo: $tipo pág. $page/${totalPages.coerceAtLeast(page)} · $total títulos")

                if (done) break
                page = next ?: break
                delay(120)
            }
        } finally {
            isIndexing = false
        }
    }
}
