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
 * original engine item for details and authorized playback resolution.
 *
 * Register only provider adapters that use documented or otherwise
 * provider-authorized catalog/playback interfaces.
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
 * Adapter between the MOV-ENGINEE library and VMOX PLAY's existing catalog model.
 *
 * This repository does not invent a provider or endpoint. Its VMOXLibrary must
 * be constructed with real MediaSource adapters before search can return results.
 */
class MovEngineeCatalogRepository(
    private val engine: VMOXLibrary
) {
    fun availableSources() = engine.availableSources()

    suspend fun search(
        query: String,
        page: Int = 1,
        pageSize: Int = 50
    ): List<EngineCatalogEntry> {
        val normalizedQuery = query.trim().takeIf { it.isNotEmpty() }
        if (normalizedQuery == null) {
            return engine.search(
                CatalogQuery(text = null, page = page, pageSize = pageSize)
            ).flatMap { it.items }.map { item ->
                EngineCatalogEntry(
                    title = item.toCatalogTitle(),
                    sourceItem = item
                )
            }
        }

        // Fetch both specific search results and general catalog items in parallel/sequence
        val specificResults = try {
            engine.search(CatalogQuery(text = normalizedQuery, page = page, pageSize = pageSize))
                .flatMap { it.items }
        } catch (_: Exception) {
            emptyList()
        }

        val generalResults = try {
            engine.search(CatalogQuery(text = null, page = 1, pageSize = 100))
                .flatMap { it.items }
        } catch (_: Exception) {
            emptyList()
        }

        // Combine and deduplicate by item id
        val combinedItems = (specificResults + generalResults).distinctBy { it.id }

        // Perform flexible client-side matching across title, description, genres, and release year
        val q = normalizedQuery.lowercase()
        val filteredItems = combinedItems.filter { item ->
            item.title.lowercase().contains(q) ||
                (item.description?.lowercase()?.contains(q) == true) ||
                item.genres.any { it.lowercase().contains(q) } ||
                (item.releaseYear?.toString()?.contains(q) == true)
        }

        val targetItems = if (filteredItems.isNotEmpty()) filteredItems else specificResults

        return targetItems.map { item ->
            EngineCatalogEntry(
                title = item.toCatalogTitle(),
                sourceItem = item
            )
        }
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
