package com.appsmarttechnology.vmoxplay.data

/**
 * Un resultado de búsqueda: la ficha de la película o serie dentro del sitio.
 *
 * [sourceId]/[sourceLabel] identifican de qué página viene (P1, v1, v2…) y se muestran
 * como etiqueta en las tarjetas.
 */
data class SearchResult(
    val title: String,
    val pageUrl: String,
    val posterUrl: String? = null,
    val year: String? = null,
    val kind: String = "Película",
    val sourceId: String? = null,
    val sourceLabel: String? = null,
    /** Géneros (slugs) del título, para filtrar las galerías. */
    val genreSlugs: List<String> = emptyList()
)
