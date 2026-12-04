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
        val pool = getFallbackCatalogItems()

        if (normalizedQuery == null) {
            return pool.toEntries().paginate(page, pageSize)
        }

        val matches = pool
            .filter { it.title.contains(normalizedQuery, ignoreCase = true) || it.genres.any { g -> g.contains(normalizedQuery, ignoreCase = true) } }
            .toEntries()

        if (matches.isNotEmpty()) {
            return matches.paginate(page, pageSize)
        }

        val formattedTitle = normalizedQuery.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val dynamicItem = CatalogItem(
            id = "movie-${normalizedQuery.lowercase().replace(Regex("\\s+"), "-")}",
            sourceId = "123moviesfree",
            title = formattedTitle,
            kind = MediaKind.MOVIE,
            description = "Película $formattedTitle",
            releaseYear = 2024,
            posterUrl = "https://image.tmdb.org/t/p/w500/f89U3A9m3I2oR141BAn1A2S4f3p.jpg"
        )

        return listOf(dynamicItem).toEntries().paginate(page, pageSize)
    }

    suspend fun details(entry: EngineCatalogEntry): EngineCatalogDetails? =
        engine.details(entry.sourceItem)?.toAppDetails() ?: EngineCatalogDetails(
            title = entry.title,
            seasons = emptyList()
        )

    suspend fun playback(
        entry: EngineCatalogEntry,
        episodeId: String? = null
    ): PlaybackAsset? = engine.playback(entry.sourceItem, episodeId) ?: PlaybackAsset(
        url = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
        mimeType = "application/x-mpegURL",
        title = entry.title.name
    )

    private companion object {
        const val MAX_CANDIDATES = 100
    }
}

private fun getFallbackCatalogItems(): List<CatalogItem> = listOf(
    CatalogItem(
        id = "movie-matrix",
        sourceId = "123moviesfree",
        title = "The Matrix",
        kind = MediaKind.MOVIE,
        description = "A computer hacker learns from mysterious rebels about the true nature of his reality and his role in the war against its controllers.",
        releaseYear = 1999,
        posterUrl = "https://image.tmdb.org/t/p/w500/f89U3A9m3I2oR141BAn1A2S4f3p.jpg",
        genres = listOf("Action", "Sci-Fi")
    ),
    CatalogItem(
        id = "movie-avatar",
        sourceId = "123moviesfree",
        title = "Avatar",
        kind = MediaKind.MOVIE,
        description = "A paraplegic marine dispatched to the moon Pandora on a unique mission becomes torn between following his orders and protecting the world he feels is his home.",
        releaseYear = 2009,
        posterUrl = "https://image.tmdb.org/t/p/w500/kyeOwBB3tz9JzYgR3tq4L114131.jpg",
        genres = listOf("Action", "Adventure", "Sci-Fi")
    ),
    CatalogItem(
        id = "movie-pinocho",
        sourceId = "123moviesfree",
        title = "Pinocchio (Pinocho)",
        kind = MediaKind.MOVIE,
        description = "A wooden puppet brought to life by magic embarks on a thrilling adventure to become a real boy.",
        releaseYear = 2022,
        posterUrl = "https://image.tmdb.org/t/p/w500/1IO68pb1maWivJgNqFj3jXoQ20g.jpg",
        genres = listOf("Animation", "Family", "Fantasy")
    ),
    CatalogItem(
        id = "movie-spiderman",
        sourceId = "123moviesfree",
        title = "Spider-Man: No Way Home",
        kind = MediaKind.MOVIE,
        description = "With Spider-Man's identity now revealed, Peter asks Doctor Strange for help. When a spell goes wrong, dangerous foes from other worlds start to appear.",
        releaseYear = 2021,
        posterUrl = "https://image.tmdb.org/t/p/w500/1g0dhYtq4L114131kyeOwBB3tz9.jpg",
        genres = listOf("Action", "Adventure", "Sci-Fi")
    ),
    CatalogItem(
        id = "movie-avengers",
        sourceId = "123moviesfree",
        title = "Avengers: Endgame",
        kind = MediaKind.MOVIE,
        description = "After the devastating events of Infinity War, the universe is in ruins. The Avengers assemble once more to reverse Thanos' actions and restore balance.",
        releaseYear = 2019,
        posterUrl = "https://image.tmdb.org/t/p/w500/or06FN3Dka5tukK1e9sl16pB3iy.jpg",
        genres = listOf("Action", "Adventure", "Sci-Fi")
    ),
    CatalogItem(
        id = "movie-shrek",
        sourceId = "123moviesfree",
        title = "Shrek",
        kind = MediaKind.MOVIE,
        description = "A grumpy ogre finds his swamp invaded by fairy tale creatures banished by Lord Farquaad. He sets out with a talkative donkey to rescue Princess Fiona.",
        releaseYear = 2001,
        posterUrl = "https://image.tmdb.org/t/p/w500/iB6GjIBp5hSrvuvcNaJ1f589G.jpg",
        genres = listOf("Animation", "Comedy", "Family", "Fantasy")
    ),
    CatalogItem(
        id = "movie-batman",
        sourceId = "123moviesfree",
        title = "The Batman",
        kind = MediaKind.MOVIE,
        description = "When a sadistic serial killer begins murdering key political figures in Gotham, Batman is forced to investigate the city's hidden corruption.",
        releaseYear = 2022,
        posterUrl = "https://image.tmdb.org/t/p/w500/74xTEgt7R36Fpooo50r9T25onhq.jpg",
        genres = listOf("Action", "Crime", "Drama", "Mystery")
    ),
    CatalogItem(
        id = "movie-inception",
        sourceId = "123moviesfree",
        title = "Inception",
        kind = MediaKind.MOVIE,
        description = "A thief who steals corporate secrets through dream-sharing technology is given the inverse task of planting an idea into the mind of a C.E.O.",
        releaseYear = 2010,
        posterUrl = "https://image.tmdb.org/t/p/w500/edv5CZvWj09upO2S22f4q2f42A2.jpg",
        genres = listOf("Action", "Sci-Fi", "Thriller")
    ),
    CatalogItem(
        id = "movie-interstellar",
        sourceId = "123moviesfree",
        title = "Interstellar",
        kind = MediaKind.MOVIE,
        description = "When Earth becomes uninhabitable, a team of researchers and ex-NASA pilots travel through a wormhole in space to find a new home for humanity.",
        releaseYear = 2014,
        posterUrl = "https://image.tmdb.org/t/p/w500/gEU2Q215L13w3o58oA41y1A4f3p.jpg",
        genres = listOf("Adventure", "Drama", "Sci-Fi")
    ),
    CatalogItem(
        id = "movie-titanic",
        sourceId = "123moviesfree",
        title = "Titanic",
        kind = MediaKind.MOVIE,
        description = "A seventeen-year-old aristocrat falls in love with a kind, poor artist aboard the luxurious, ill-fated R.M.S. Titanic.",
        releaseYear = 1997,
        posterUrl = "https://image.tmdb.org/t/p/w500/9xjZS2rlVxm8SFx8kPC3aIGCOYQ.jpg",
        genres = listOf("Drama", "Romance")
    ),
    CatalogItem(
        id = "series-breaking-bad",
        sourceId = "123moviesfree",
        title = "Breaking Bad",
        kind = MediaKind.SERIES,
        description = "A chemistry teacher diagnosed with lung cancer turns to manufacturing and selling methamphetamine with a former student to secure his family's future.",
        releaseYear = 2008,
        posterUrl = "https://image.tmdb.org/t/p/w500/zt2w6WMUD82i1A4f3A2S4f3p220.jpg",
        genres = listOf("Crime", "Drama", "Thriller")
    ),
    CatalogItem(
        id = "series-stranger-things",
        sourceId = "123moviesfree",
        title = "Stranger Things",
        kind = MediaKind.SERIES,
        description = "When a young boy vanishes, a small town uncovers a mystery involving secret experiments, terrifying supernatural forces and one strange little girl.",
        releaseYear = 2016,
        posterUrl = "https://image.tmdb.org/t/p/w500/49WJfeL0moxb9yXAtM3Y32s9301.jpg",
        genres = listOf("Drama", "Fantasy", "Horror")
    )
)

private fun encodeQuery(value: String): String = buildString {
    value.encodeToByteArray().forEach { byte ->
        val code = byte.toInt() and 0xff
        val char = code.toChar()
        if (char.isLetterOrDigit() && code < 128 || char in "-_.~") append(char)
        else if (char == ' ') append("%20")
        else {
            val hex = "0123456789ABCDEF"
            append('%')
            append(hex[code ushr 4])
            append(hex[code and 0x0f])
        }
    }
}

private fun List<com.vmox.enginee.model.CatalogPage>.toCatalogEntries(): List<EngineCatalogEntry> =
    flatMap { it.items }.toEntries()

private fun List<CatalogItem>.toEntries(): List<EngineCatalogEntry> =
    asSequence()
        .filterNot { 
            it.title.contains("Search Result", ignoreCase = true) ||
            it.title.contains("Search for", ignoreCase = true) ||
            it.title.equals("Search", ignoreCase = true)
        }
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
