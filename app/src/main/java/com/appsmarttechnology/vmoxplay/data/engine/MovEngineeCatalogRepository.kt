package com.appsmarttechnology.vmoxplay.data.engine

import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle
import com.appsmarttechnology.vmoxplay.data.model.Episode as AppEpisode
import com.appsmarttechnology.vmoxplay.data.model.Season as AppSeason
import com.vmox.enginee.VMOXLibrary
import com.vmox.enginee.model.CatalogItem
import com.vmox.enginee.model.CatalogQuery
import com.vmox.enginee.model.MediaKind
import com.vmox.enginee.model.MediaDetails
import com.vmox.enginee.playback.PlaybackAsset

/**
 * Keeps MOV-ENGINEE types out of the Compose layer while preserving the
 * original engine item for details and playback resolution.
 */
data class EngineCatalogEntry(
    val title: CatalogTitle,
    val sourceItem: CatalogItem
)

data class EngineCatalogDetails(
    val title: CatalogTitle,
    val seasons: List<AppSeason>
)

/**
 * Adapter between MOV-ENGINEE and VMOX PLAY.
 *
 * Search is delegated to MOV-ENGINEE exactly once per user query. This layer
 * must not fetch unrelated unfiltered pages or fabricate matches when the
 * engine returns an empty result.
 */
class MovEngineeCatalogRepository(
    private val engine: VMOXLibrary
) {
    suspend fun search(
        query: String,
        page: Int = 1,
        pageSize: Int = 30
    ): List<EngineCatalogEntry> {
        val normalizedQuery = query.trim().takeIf { it.isNotEmpty() }

        val pages = engine.search(
            CatalogQuery(
                text = normalizedQuery,
                page = page,
                pageSize = pageSize
            )
        )

        return pages
            .asSequence()
            .flatMap { it.items.asSequence() }
            .distinctBy { "${it.sourceId}:${it.id}" }
            .map { item ->
                EngineCatalogEntry(
                    title = item.toCatalogTitle(),
                    sourceItem = item
                )
            }
            .toList()
    }

    suspend fun details(entry: EngineCatalogEntry): EngineCatalogDetails? =
        engine.details(entry.sourceItem)?.toAppDetails()

    suspend fun playback(
        entry: EngineCatalogEntry,
        episodeId: String? = null
    ): PlaybackAsset? = engine.playback(entry.sourceItem, episodeId)
}

internal fun CatalogItem.toCatalogTitle(): CatalogTitle {
    val colors = when (kind) {
        MediaKind.MOVIE -> 0xFF31566A to 0xFF172B42
        MediaKind.SERIES -> 0xFF62506F to 0xFF25253D
    }

    return CatalogTitle(
        id = "$sourceId:$id",
        name = title,
        year = releaseYear?.toString() ?: "—",
        genre = genres.joinToString(" · ").ifBlank { "General" },
        rating = "—",
        type = when (kind) {
            MediaKind.MOVIE -> "Película"
            MediaKind.SERIES -> "Serie"
        },
        startColor = colors.first,
        endColor = colors.second,
        initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
        synopsis = description?.takeIf { it.isNotBlank() }
            ?: "Sin sinopsis disponible."
    )
}

internal fun MediaDetails.toAppDetails(): EngineCatalogDetails {
    val enrichedTitle = item.toCatalogTitle().copy(
        synopsis = synopsis?.takeIf { it.isNotBlank() }
            ?: item.description?.takeIf { it.isNotBlank() }
            ?: "Sin sinopsis disponible."
    )
    val appSeasons = seasons.map { season ->
        AppSeason(
            number = season.number,
            episodes = season.episodes.map { episode ->
                AppEpisode(
                    number = episode.number,
                    name = episode.title,
                    duration = "Duración no disponible",
                    synopsis = episode.description?.takeIf { it.isNotBlank() }
                        ?: "Sin descripción disponible."
                )
            }
        )
    }
    return EngineCatalogDetails(title = enrichedTitle, seasons = appSeasons)
}
