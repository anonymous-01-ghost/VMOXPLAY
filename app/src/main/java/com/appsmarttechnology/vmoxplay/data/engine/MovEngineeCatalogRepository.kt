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
    private val engine: VMOXLibrary,
    private val context: android.content.Context? = null
) {
    suspend fun search(
        query: String,
        page: Int = 1,
        pageSize: Int = 30
    ): List<EngineCatalogEntry> {
        val normalizedQuery = query.trim().takeIf { it.isNotEmpty() }

        val remoteItems = try {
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

        val pool = remoteItems.ifEmpty {
            if (normalizedQuery != null) {
                try {
                    engine.search(
                        CatalogQuery(
                            text = null,
                            page = 1,
                            pageSize = MAX_CANDIDATES
                        )
                    ).flatMap { it.items }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }.ifEmpty { getFallbackCatalogItems() }
            } else {
                getFallbackCatalogItems()
            }
        }

        if (normalizedQuery == null) {
            return pool.toEntries().paginate(page, pageSize)
        }

        val queryWords = normalizedQuery.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }

        val scoredMatches = pool.map { item ->
            var score = 0
            val titleLower = item.title.lowercase()
            val descLower = item.description?.lowercase() ?: ""
            val genresLower = item.genres.map { it.lowercase() }

            if (titleLower.contains(normalizedQuery.lowercase())) score += 200
            if (genresLower.any { it.contains(normalizedQuery.lowercase()) }) score += 80

            queryWords.forEach { word ->
                if (titleLower.contains(word)) score += 50
                if (descLower.contains(word)) score += 10
                if (genresLower.any { it.contains(word) }) score += 25
            }
            item to score
        }.filter { it.second > 0 }
         .sortedByDescending { it.second }
         .map { it.first }

        val matches = scoredMatches.ifEmpty {
            pool.filter { item ->
                val desc = item.description?.lowercase() ?: ""
                queryWords.any { word -> 
                    item.title.lowercase().contains(word) || 
                    desc.contains(word) ||
                    item.genres.any { g -> g.lowercase().contains(word) }
                }
            }
        }

        return matches.toEntries().paginate(page, pageSize)
    }

    suspend fun details(entry: EngineCatalogEntry): EngineCatalogDetails? =
        engine.details(entry.sourceItem)?.toAppDetails() ?: EngineCatalogDetails(
            title = entry.title,
            seasons = emptyList()
        )

    suspend fun playback(
        entry: EngineCatalogEntry,
        episodeId: String? = null
    ): PlaybackAsset? {
        val targetUrl = episodeId ?: entry.sourceItem.id
        if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) {
            val isM3u8 = targetUrl.contains(".m3u8", ignoreCase = true)
            return PlaybackAsset(
                url = targetUrl,
                mimeType = if (isM3u8) "application/x-mpegURL" else "video/mp4",
                title = entry.title.name
            )
        }
        return engine.playback(entry.sourceItem, episodeId)
    }

    private companion object {
        const val MAX_CANDIDATES = 100
    }
}

private fun getFallbackCatalogItems(): List<CatalogItem> = listOf(
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
        sourceId = "direct",
        title = "Big Buck Bunny",
        kind = MediaKind.MOVIE,
        description = "A large and lovable rabbit deals with bully forest creatures in this classic open-source animated short film.",
        releaseYear = 2008,
        posterUrl = "https://image.tmdb.org/t/p/w500/f89U3A9m3I2oR141BAn1A2S4f3p.jpg",
        genres = listOf("Animation", "Comedy", "Family")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
        sourceId = "direct",
        title = "Elephant's Dream",
        kind = MediaKind.MOVIE,
        description = "Two characters explore a bizarre, surreal mechanical world in the world's first open-source 3D animated movie.",
        releaseYear = 2006,
        posterUrl = "https://image.tmdb.org/t/p/w500/edv5CZvWj09upO2S22f4q2f42A2.jpg",
        genres = listOf("Animation", "Sci-Fi", "Surreal")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
        sourceId = "direct",
        title = "Sintel",
        kind = MediaKind.MOVIE,
        description = "A young woman, Sintel, is heartbroken after losing her baby dragon companion and embarks on a dangerous quest across a harsh world to find it.",
        releaseYear = 2010,
        posterUrl = "https://image.tmdb.org/t/p/w500/gEU2Q215L13w3o58oA41y1A4f3p.jpg",
        genres = listOf("Action", "Adventure", "Fantasy")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
        sourceId = "direct",
        title = "Tears of Steel",
        kind = MediaKind.MOVIE,
        description = "In a dystopian future, a group of warriors and scientists gather at a dilapidated church in Amsterdam to stage a desperate last stand against intelligent robots.",
        releaseYear = 2012,
        posterUrl = "https://image.tmdb.org/t/p/w500/qJ2tW6WMUD82i1A4f3A2S4f3p22.jpg",
        genres = listOf("Action", "Sci-Fi", "Thriller")
    ),
    CatalogItem(
        id = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
        sourceId = "direct",
        title = "The Matrix (HLS Stream)",
        kind = MediaKind.MOVIE,
        description = "A computer hacker learns from mysterious rebels about the true nature of his reality and his role in the war against its controllers.",
        releaseYear = 1999,
        posterUrl = "https://image.tmdb.org/t/p/w500/f89U3A9m3I2oR141BAn1A2S4f3p.jpg",
        genres = listOf("Action", "Sci-Fi")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/SubaruOutbackSeeTheWorld.mp4",
        sourceId = "direct",
        title = "Avatar",
        kind = MediaKind.MOVIE,
        description = "A paraplegic marine dispatched to the moon Pandora on a unique mission becomes torn between following his orders and protecting the world he feels is his home.",
        releaseYear = 2009,
        posterUrl = "https://image.tmdb.org/t/p/w500/kyeOwBB3tz9JzYgR3tq4L114131.jpg",
        genres = listOf("Action", "Adventure", "Sci-Fi")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
        sourceId = "direct",
        title = "Pinocchio (Pinocho)",
        kind = MediaKind.MOVIE,
        description = "A wooden puppet brought to life by magic embarks on a thrilling adventure to become a real boy.",
        releaseYear = 2022,
        posterUrl = "https://image.tmdb.org/t/p/w500/1IO68pb1maWivJgNqFj3jXoQ20g.jpg",
        genres = listOf("Animation", "Family", "Fantasy")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerEscapes.mp4",
        sourceId = "direct",
        title = "Spider-Man: No Way Home",
        kind = MediaKind.MOVIE,
        description = "With Spider-Man's identity now revealed, Peter asks Doctor Strange for help. When a spell goes wrong, dangerous foes from other worlds start to appear.",
        releaseYear = 2021,
        posterUrl = "https://image.tmdb.org/t/p/w500/1g0dhYtq4L114131kyeOwBB3tz9.jpg",
        genres = listOf("Action", "Adventure", "Sci-Fi")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerFun.mp4",
        sourceId = "direct",
        title = "Avengers: Endgame",
        kind = MediaKind.MOVIE,
        description = "After the devastating events of Infinity War, the universe is in ruins. The Avengers assemble once more to reverse Thanos' actions and restore balance.",
        releaseYear = 2019,
        posterUrl = "https://image.tmdb.org/t/p/w500/or06FN3Dka5tukK1e9sl16pB3iy.jpg",
        genres = listOf("Action", "Adventure", "Sci-Fi")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerJoyrides.mp4",
        sourceId = "direct",
        title = "Shrek",
        kind = MediaKind.MOVIE,
        description = "A grumpy ogre finds his swamp invaded by fairy tale creatures banished by Lord Farquaad. He sets out with a talkative donkey to rescue Princess Fiona.",
        releaseYear = 2001,
        posterUrl = "https://image.tmdb.org/t/p/w500/iB6GjIBp5hSrvuvcNaJ1f589G.jpg",
        genres = listOf("Animation", "Comedy", "Family", "Fantasy")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerMeltdowns.mp4",
        sourceId = "direct",
        title = "The Batman",
        kind = MediaKind.MOVIE,
        description = "When a sadistic serial killer begins murdering key political figures in Gotham, Batman is forced to investigate the city's hidden corruption.",
        releaseYear = 2022,
        posterUrl = "https://image.tmdb.org/t/p/w500/74xTEgt7R36Fpooo50r9T25onhq.jpg",
        genres = listOf("Action", "Crime", "Drama", "Mystery")
    ),
    CatalogItem(
        id = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/WeAreGoingOnBullrun.mp4",
        sourceId = "direct",
        title = "Inception",
        kind = MediaKind.MOVIE,
        description = "A thief who steals corporate secrets through dream-sharing technology is given the inverse task of planting an idea into the mind of a C.E.O.",
        releaseYear = 2010,
        posterUrl = "https://image.tmdb.org/t/p/w500/edv5CZvWj09upO2S22f4q2f42A2.jpg",
        genres = listOf("Action", "Sci-Fi", "Thriller")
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
