package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle

object CatalogFilters {
    fun filterByCategory(titles: List<CatalogTitle>, category: String): List<CatalogTitle> =
        titles.filter { title ->
            when (category) {
                "Todo" -> true
                "Películas" -> title.type == "Película"
                "Series" -> title.type == "Serie"
                else -> title.genre.contains(category, ignoreCase = true)
            }
        }
}
