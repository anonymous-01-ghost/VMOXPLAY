package com.appsmarttechnology.vmoxplay.data

/** Una página del catálogo: elementos y número de la página siguiente (o null). */
data class CatalogPage(
    val items: List<SearchResult>,
    val nextPage: Int?,
    val totalPages: Int = 0
)
