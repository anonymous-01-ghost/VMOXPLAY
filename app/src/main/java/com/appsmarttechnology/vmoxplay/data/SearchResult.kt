package com.appsmarttechnology.vmoxplay.data

/** Un resultado de búsqueda: la ficha de la película o serie dentro del sitio. */
data class SearchResult(
    val title: String,
    val pageUrl: String,
    val posterUrl: String? = null,
    val year: String? = null,
    val kind: String = "Película"
)
