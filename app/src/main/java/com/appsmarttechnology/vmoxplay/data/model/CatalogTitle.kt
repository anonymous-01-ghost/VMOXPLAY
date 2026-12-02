package com.appsmarttechnology.vmoxplay.data.model

data class CatalogTitle(
    val id: String,
    val name: String,
    val year: String,
    val genre: String,
    val rating: String,
    val type: String,
    val startColor: Long,
    val endColor: Long,
    val initial: String,
    val synopsis: String = "Sinopsis pendiente de conectar al catálogo."
)
