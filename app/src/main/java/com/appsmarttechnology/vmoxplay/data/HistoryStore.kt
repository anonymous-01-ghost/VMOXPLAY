package com.appsmarttechnology.vmoxplay.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Entrada del historial: qué se estaba viendo y por dónde iba. */
data class HistoryEntry(
    val key: String,
    val title: String,
    val subtitle: String?,
    val posterUrl: String?,
    val pageUrl: String,
    val playerUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val kind: String,
    val updatedAt: Long
) {
    val progress: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    val hasProgress: Boolean get() = positionMs > 15_000 && durationMs > 0 && progress < 0.98f
}

/** Historial local persistente (SharedPreferences + JSON). */
class HistoryStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val entries = ArrayList<HistoryEntry>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val key = item.optString("key")
            if (key.isBlank()) continue
            entries += HistoryEntry(
                key = key,
                title = item.optString("title"),
                subtitle = item.optString("subtitle").ifBlank { null },
                posterUrl = item.optString("poster").ifBlank { null },
                pageUrl = item.optString("pageUrl"),
                playerUrl = item.optString("playerUrl").ifBlank { null },
                positionMs = item.optLong("position"),
                durationMs = item.optLong("duration"),
                kind = item.optString("kind").ifBlank { "movie" },
                updatedAt = item.optLong("updatedAt")
            )
        }
        return entries
    }

    fun recent(limit: Int = 12): List<HistoryEntry> =
        all().sortedByDescending { it.updatedAt }.take(limit)

    fun find(key: String): HistoryEntry? = all().firstOrNull { it.key == key }

    fun save(entry: HistoryEntry) {
        val entries = all().filterNot { it.key == entry.key }.toMutableList()
        entries += entry
        write(entries.sortedByDescending { it.updatedAt }.take(MAX_ENTRIES))
    }

    fun remove(key: String) {
        write(all().filterNot { it.key == key })
    }

    fun clear() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    private fun write(entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("key", entry.key)
                    put("title", entry.title)
                    put("subtitle", entry.subtitle.orEmpty())
                    put("poster", entry.posterUrl.orEmpty())
                    put("pageUrl", entry.pageUrl)
                    put("playerUrl", entry.playerUrl.orEmpty())
                    put("position", entry.positionMs)
                    put("duration", entry.durationMs)
                    put("kind", entry.kind)
                    put("updatedAt", entry.updatedAt)
                }
            )
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    private companion object {
        const val PREFS = "vmox_history"
        const val KEY_ENTRIES = "entries"
        const val MAX_ENTRIES = 40
    }
}
