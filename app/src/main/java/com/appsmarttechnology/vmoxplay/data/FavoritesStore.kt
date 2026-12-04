package com.appsmarttechnology.vmoxplay.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Un título guardado en "Mi lista". */
data class FavoriteEntry(
    val title: String,
    val pageUrl: String,
    val posterUrl: String?,
    val year: String?,
    val kind: String
) {
    fun toSearchResult(): SearchResult = SearchResult(
        title = title,
        pageUrl = pageUrl,
        posterUrl = posterUrl,
        year = year,
        kind = kind
    )
}

/** Favoritos locales persistentes (SharedPreferences + JSON). */
class FavoritesStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(): List<FavoriteEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val entries = ArrayList<FavoriteEntry>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val pageUrl = item.optString("pageUrl")
            if (pageUrl.isBlank()) continue
            entries += FavoriteEntry(
                title = item.optString("title"),
                pageUrl = pageUrl,
                posterUrl = item.optString("poster").ifBlank { null },
                year = item.optString("year").ifBlank { null },
                kind = item.optString("kind").ifBlank { "Película" }
            )
        }
        return entries
    }

    fun contains(pageUrl: String): Boolean = all().any { it.pageUrl == pageUrl }

    /** Añade o quita el título y devuelve `true` si queda como favorito. */
    fun toggle(entry: FavoriteEntry): Boolean {
        val entries = all().toMutableList()
        val existing = entries.firstOrNull { it.pageUrl == entry.pageUrl }
        return if (existing != null) {
            entries.remove(existing)
            write(entries)
            false
        } else {
            entries.add(0, entry)
            write(entries)
            true
        }
    }

    fun remove(pageUrl: String) {
        write(all().filterNot { it.pageUrl == pageUrl })
    }

    private fun write(entries: List<FavoriteEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("title", entry.title)
                    put("pageUrl", entry.pageUrl)
                    put("poster", entry.posterUrl.orEmpty())
                    put("year", entry.year.orEmpty())
                    put("kind", entry.kind)
                }
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val PREFS = "vmox_favorites"
        const val KEY = "entries"
    }
}
