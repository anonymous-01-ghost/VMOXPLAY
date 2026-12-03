package com.appsmarttechnology.vmoxplay.data.engine

import com.appsmarttechnology.vmoxplay.data.catalog.CatalogSearch
import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle
import com.appsmarttechnology.vmoxplay.data.model.Episode as AppEpisode
import com.appsmarttechnology.vmoxplay.data.model.Season as AppSeason
import com.vmox.enginee.VMOXLibrary
import com.vmox.enginee.model.CatalogItem
import com.vmox.enginee.model.CatalogQuery
import com.vmox.enginee.model.MediaKind
import com.vmox.enginee.model.MediaDetails
import com.vmox.enginee.playback.PlaybackAsset
import kotlinx.coroutines.CancellationException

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
 * The provider search is attempted first. If it returns no usable matches,
 * VMOX searches the catalog supplied by MOV-ENGINEE and filters those items
 * locally. The fallback never returns the unfiltered catalog for a non-empty
 * query.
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

        if (normalizedQuery == null) {
            return engine.search(
                CatalogQuery(
                    text = null,
                    page = page,
                    pageSize = pageSize
                )
            ).toEntries()
        }

        // The current provider adapter returns one result page and does not
        // implement remote page offsets. Fetch one bounded candidate page and
        // paginate the filtered matches locally.
        val directItems = try {
            engine.search(
                CatalogQuery(
                    text = normalizedQuery,
                    page = 1,
                    pageSize = MAX_CANDIDATES
                )
            ).flatMap { it.items }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }

        val directMatches = directItems
            .toEntries()
            .filterByQuery(normalizedQuery)

        if (directMatches.isNotEmpty()) {
            return directMatches.paginate(page, pageSize)
        }

        // Search the catalog through MOV-ENGINEE, not through a second source.
        // This supports providers whose catalog endpoint works while their
        // dedicated search endpoint is unavailable.
        val catalogItems = engine.search(
            CatalogQuery(
                text = null,
                page = 1,
                pageSize = MAX_CANDIDATES
            )
        ).flatMap { it.items }

        return catalogItems
            .toEntries()
            .filterByQuery(normalizedQuery)
            .paginate(page, pageSize)
    }

    suspend fun details(entry: EngineCatalogEntry): EngineCatalogDetails? =
        engine.details(entry.sourceItem)?.toAppDetails()

    suspend fun playback(
        entry: EngineCatalogEntry,
        episodeId: String? = null
    ): PlaybackAsset? = engine.playback(entry.sourceItem, episodeId)

    private companion object {
        const val MAX_CANDIDATES = 100
    }
}

private fun List<com.vmox.enginee.model.CatalogPage>.toEntries(): List<EngineCatalogEntry> =
    asSequence()
        .flatMap { it.items.asSequence() }
        .toEntries()

private fun List<CatalogItem>.toEntries(): List<EngineCatalogEntry> =
    asSequence()
        .filterNot { it.title.trim().startsWith("Search Results", ignoreCase = true) }
        .distinctBy { "${it.sourceId}:${it.id}" }
        .map { item ->
            EngineCatalogEntry(
                title = item.toCatalogTitle(),
                sourceItem = item
            )
        }
        .toList()

private fun List<EngineCatalogEntry>.filterByQuery(query: String): List<EngineCatalogEntry> {
    val matchedIds = CatalogSearch.search(map { it.title }, query)
        .mapTo(mutableSetOf()) { it.id }
    return filter { it.title.id in matchedIds }
}

private fun List<EngineCatalogEntry>.paginate(page: Int, pageSize: Int): List<EngineCatalogEntry> {
    require(page >= 1) { "Page must be at least 1" }
    require(pageSize in 1..100) { "Page size must be between 1 and 100" }
    val startIndex = ((page - 1).toLong() * pageSize)
        .coerceAtMost(Int.MAX_VALUE.toLong())
        .toInt()
    return drop(startIndex).take(pageSize)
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
