package com.appsmarttechnology.vmoxplay.data

/** Un episodio concreto de una serie, ya con su enlace de reproductor. */
data class EpisodeItem(
    val season: Int,
    val number: Int,
    val title: String,
    val overview: String?,
    val runtimeMinutes: Int?,
    val stillUrl: String?,
    val playerUrl: String?,
    val playable: Boolean,
    val key: String
) {
    val label: String get() = "T${season}E$number"
}
