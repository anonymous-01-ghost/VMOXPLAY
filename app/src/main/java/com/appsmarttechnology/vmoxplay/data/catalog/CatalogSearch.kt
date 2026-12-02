package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle

object CatalogSearch {
    fun search(titles: List<CatalogTitle>, rawQuery: String): List<CatalogTitle> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return titles
        return titles.filter { title ->
            title.name.contains(query, ignoreCase = true) ||
                title.genre.contains(query, ignoreCase = true) ||
                title.type.contains(query, ignoreCase = true) ||
                title.year.contains(query, ignoreCase = true)
        }
    }
}
