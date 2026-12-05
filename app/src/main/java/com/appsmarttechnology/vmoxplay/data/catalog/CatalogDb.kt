package com.appsmarttechnology.vmoxplay.data.catalog

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.appsmarttechnology.vmoxplay.data.SearchResult

/** Un título tal y como se guarda en el catálogo local. */
data class IndexedTitle(
    val sourceId: String,
    val title: String,
    val year: String?,
    val kind: String,
    val url: String,
    val poster: String?
)

/** Progreso de indexado por fuente y tipo (movie/serie). */
data class IndexState(
    val sourceId: String,
    val kind: String,
    val nextPage: Int,
    val totalPages: Int,
    val done: Boolean,
    val updatedAt: Long
)

/**
 * Catálogo local con SQLite + FTS.
 *
 * La búsqueda se resuelve en local (instantánea) y el indexador va llenando la base
 * desde cada fuente. El JSON no se usa en tiempo de ejecución: es lento de parsear y
 * no permite búsqueda de texto.
 */
class CatalogDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "vmox_catalog.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sources(
                id TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                name TEXT NOT NULL,
                domain TEXT NOT NULL,
                provider TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE titles(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                source_id TEXT NOT NULL,
                title TEXT NOT NULL,
                year TEXT,
                kind TEXT,
                url TEXT NOT NULL,
                poster TEXT,
                UNIQUE(source_id, url)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_titles_source ON titles(source_id)")
        // FTS4 "plano": guarda una copia de los campos necesarios para buscar y pintar
        // la tarjeta sin necesidad de JOIN (Android no soporta FTS5 ni content_rowid).
        db.execSQL(
            """
            CREATE VIRTUAL TABLE titles_fts USING fts4(
                title,
                source_id,
                year,
                kind,
                url,
                poster,
                tokenize=unicode61
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE index_state(
                source_id TEXT NOT NULL,
                kind TEXT NOT NULL,
                next_page INTEGER NOT NULL DEFAULT 1,
                total_pages INTEGER NOT NULL DEFAULT 0,
                done INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(source_id, kind)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS titles_fts")
        db.execSQL("DROP TABLE IF EXISTS titles")
        db.execSQL("DROP TABLE IF EXISTS sources")
        db.execSQL("DROP TABLE IF EXISTS index_state")
        onCreate(db)
    }

    // ---------------------------------------------------------------- Fuentes

    fun upsertSources(sources: List<Source>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            sources.forEach { source ->
                val values = ContentValues().apply {
                    put("id", source.id)
                    put("label", source.label)
                    put("name", source.name)
                    put("domain", source.domain)
                    put("provider", source.kind.name)
                    put("enabled", if (source.enabled) 1 else 0)
                }
                db.insertWithOnConflict("sources", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------------------------------------------------------------- Títulos

    /** Inserta los títulos nuevos (ignora duplicados) y los añade al índice FTS. */
    fun insertTitles(items: List<IndexedTitle>): Int {
        if (items.isEmpty()) return 0
        val db = writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            items.forEach { item ->
                val values = ContentValues().apply {
                    put("source_id", item.sourceId)
                    put("title", item.title)
                    put("year", item.year)
                    put("kind", item.kind)
                    put("url", item.url)
                    put("poster", item.poster)
                }
                val id = db.insertWithOnConflict("titles", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                if (id != -1L) {
                    db.execSQL(
                        "INSERT INTO titles_fts(title, source_id, year, kind, url, poster) VALUES (?, ?, ?, ?, ?, ?)",
                        arrayOf(item.title, item.sourceId, item.year, item.kind, item.url, item.poster)
                    )
                    inserted += 1
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    fun countTitles(sourceId: String? = null): Int {
        val cursor = if (sourceId == null) {
            readableDatabase.rawQuery("SELECT COUNT(*) FROM titles", null)
        } else {
            readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM titles WHERE source_id = ?",
                arrayOf(sourceId)
            )
        }
        return cursor.use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    fun countsBySource(): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        readableDatabase.rawQuery(
            "SELECT source_id, COUNT(*) FROM titles GROUP BY source_id",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(0)] = cursor.getInt(1)
            }
        }
        return result
    }

    /** Búsqueda local con FTS; devuelve resultados ya etiquetados con su fuente. */
    fun search(query: String, limit: Int = 120): List<SearchResult> {
        val terms = query.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { "${it.replace("\"", "")}*" }
        if (terms.isBlank()) return emptyList()

        val sql = """
            SELECT title, year, kind, url, poster, source_id
            FROM titles_fts
            WHERE titles_fts MATCH ?
            ORDER BY length(title)
            LIMIT ?
        """.trimIndent()

        val results = ArrayList<SearchResult>()
        runCatching {
            readableDatabase.rawQuery(sql, arrayOf(terms, limit.toString())).use { cursor ->
                while (cursor.moveToNext()) {
                    val sourceId = cursor.getString(5)
                    val kind = cursor.getString(2)
                    results += SearchResult(
                        title = cursor.getString(0),
                        pageUrl = cursor.getString(3),
                        posterUrl = cursor.getString(4),
                        year = cursor.getString(1),
                        kind = if (kind == "serie") "Serie" else "Película",
                        sourceId = sourceId,
                        sourceLabel = SourceRegistry.byId(sourceId)?.label ?: sourceId
                    )
                }
            }
        }
        return results
    }

    // ---------------------------------------------------------------- Progreso

    fun getState(sourceId: String, kind: String): IndexState {
        readableDatabase.rawQuery(
            "SELECT next_page, total_pages, done, updated_at FROM index_state WHERE source_id = ? AND kind = ?",
            arrayOf(sourceId, kind)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return IndexState(
                    sourceId = sourceId,
                    kind = kind,
                    nextPage = cursor.getInt(0),
                    totalPages = cursor.getInt(1),
                    done = cursor.getInt(2) == 1,
                    updatedAt = cursor.getLong(3)
                )
            }
        }
        return IndexState(sourceId, kind, 1, 0, false, 0)
    }

    fun setState(
        sourceId: String,
        kind: String,
        nextPage: Int,
        totalPages: Int,
        done: Boolean
    ) {
        val values = ContentValues().apply {
            put("source_id", sourceId)
            put("kind", kind)
            put("next_page", nextPage)
            put("total_pages", totalPages)
            put("done", if (done) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict(
            "index_state", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }
}
