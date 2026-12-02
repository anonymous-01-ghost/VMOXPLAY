package com.appsmarttechnology.vmoxplay.data.model

data class Episode(
    val number: Int,
    val name: String,
    val duration: String,
    val synopsis: String
)

data class Season(
    val number: Int,
    val episodes: List<Episode>
)
