package com.appsmarttechnology.vmoxplay.data

/** Actor o actriz del reparto. */
data class CastMember(
    val name: String,
    val role: String?,
    val photoUrl: String?
)

/** Temporada de una serie. */
data class SeasonInfo(
    val number: Int,
    val name: String,
    val episodeCount: Int,
    val posterUrl: String?
)

/** Ficha completa de una película o serie. */
data class TitleDetails(
    val key: String,
    val kind: String,
    val title: String,
    val overview: String?,
    val year: String?,
    val runtimeMinutes: Int?,
    val rating: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val genres: List<String>,
    val cast: List<CastMember>,
    val seasons: List<SeasonInfo>,
    val episodeItemId: Int?
) {
    val isSeries: Boolean get() = kind == "serie"
}
