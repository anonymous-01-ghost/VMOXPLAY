package com.appsmarttechnology.vmoxplay.data.engine

import com.vmox.enginee.VMOXLibrary
import com.vmox.enginee.model.CatalogItem
import com.vmox.enginee.model.CatalogPage
import com.vmox.enginee.model.CatalogQuery
import com.vmox.enginee.model.Episode as EngineEpisode
import com.vmox.enginee.model.MediaDetails
import com.vmox.enginee.model.MediaKind
import com.vmox.enginee.model.Season as EngineSeason
import com.vmox.enginee.registry.SourceRegistry
import com.vmox.enginee.source.MediaSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class MovEngineeCatalogRepositoryTest {

    @Test
    fun movieItemMapsToTheExistingCatalogModel() {
        val sourceItem = CatalogItem(
            id = "movie-01",
            sourceId = "catalog-a",
            title = "The Example Film",
            kind = MediaKind.MOVIE,
            description = "A sample synopsis.",
            releaseYear = 2024,
            genres = listOf("Drama", "Adventure")
        )

        val mapped = sourceItem.toCatalogTitle()

        assertEquals("catalog-a:movie-01", mapped.id)
        assertEquals("The Example Film", mapped.name)
        assertEquals("2024", mapped.year)
        assertEquals("Drama · Adventure", mapped.genre)
        assertEquals("Película", mapped.type)
        assertEquals("T", mapped.initial)
        assertEquals("A sample synopsis.", mapped.synopsis)
    }

    @Test
    fun seriesWithoutOptionalMetadataUsesSafeDefaults() {
        val sourceItem = CatalogItem(
            id = "series-02",
            sourceId = "catalog-b",
            title = "Sample Series",
            kind = MediaKind.SERIES
        )

        val mapped = sourceItem.toCatalogTitle()

        assertEquals("catalog-b:series-02", mapped.id)
        assertEquals("—", mapped.year)
        assertEquals("General", mapped.genre)
        assertEquals("Serie", mapped.type)
        assertEquals("S", mapped.initial)
        assertEquals("Sin sinopsis disponible.", mapped.synopsis)
    }

    @Test
    fun extractedSeriesDetailsMapSeasonsAndEpisodesToAppModels() {
        val item = CatalogItem(
            id = "series-03",
            sourceId = "catalog-c",
            title = "Sample Series",
            kind = MediaKind.SERIES,
            description = "Catalog description"
        )
        val details = MediaDetails(
            item = item,
            synopsis = "Full series synopsis",
            seasons = listOf(
                EngineSeason(
                    number = 1,
                    title = "First season",
                    episodes = listOf(
                        EngineEpisode(
                            id = "episode-1",
                            number = 1,
                            title = "Pilot",
                            description = "The first episode."
                        )
                    )
                )
            )
        )

        val mapped = details.toAppDetails()

        assertEquals("Full series synopsis", mapped.title.synopsis)
        assertEquals(1, mapped.seasons.size)
        assertEquals(1, mapped.seasons.single().number)
        assertEquals("Pilot", mapped.seasons.single().episodes.single().name)
        assertEquals("Duración no disponible", mapped.seasons.single().episodes.single().duration)
        assertEquals("The first episode.", mapped.seasons.single().episodes.single().synopsis)
    }

    @Test
    fun searchUsesDirectMovEngineeResultsAndPaginatesMatchesLocally() = runBlocking {
        val source = FakeMediaSource(
            listOf(
                movie("matrix-1", "The Matrix"),
                movie("matrix-2", "The Matrix Reloaded"),
                movie("other-1", "Another Film")
            )
        )
        val repository = repository(source)

        val results = repository.search("  matrix  ", page = 2, pageSize = 1)

        assertEquals(1, source.searchCalls)
        assertEquals("matrix", source.receivedQueries.single().text)
        assertEquals(1, source.receivedQueries.single().page)
        assertEquals(100, source.receivedQueries.single().pageSize)
        assertEquals(listOf("The Matrix Reloaded"), results.map { it.title.name })
    }

    @Test
    fun searchFallsBackToMovEngineeCatalogWhenDirectSearchHasNoItems() = runBlocking {
        val source = FakeMediaSource(
            catalog = listOf(
                movie("matrix-1", "The Matrix"),
                movie("other-1", "Another Film")
            ),
            returnEmptyForTextQuery = true
        )
        val repository = repository(source)

        val results = repository.search("matrix")

        assertEquals(2, source.searchCalls)
        assertEquals("matrix", source.receivedQueries.first().text)
        assertEquals(null, source.receivedQueries.last().text)
        assertEquals(listOf("The Matrix"), results.map { it.title.name })
    }

    @Test
    fun searchWithNoMatchesReturnsEmptyInsteadOfUnfilteredCatalog() = runBlocking {
        val source = FakeMediaSource(
            listOf(
                movie("movie-1", "The Matrix"),
                movie("movie-2", "Another Film")
            )
        )
        val repository = repository(source)

        val results = repository.search("title-that-does-not-exist")

        assertEquals(2, source.searchCalls)
        assertEquals("title-that-does-not-exist", source.receivedQueries.first().text)
        assertEquals(null, source.receivedQueries.last().text)
        assertEquals(0, results.size)
    }

    private fun repository(source: FakeMediaSource): MovEngineeCatalogRepository {
        val registry = SourceRegistry().apply { register(source) }
        return MovEngineeCatalogRepository(VMOXLibrary(registry))
    }

    private fun movie(id: String, title: String) = CatalogItem(
        id = id,
        sourceId = "test-source",
        title = title,
        kind = MediaKind.MOVIE
    )

    private class FakeMediaSource(
        private val catalog: List<CatalogItem>,
        private val returnEmptyForTextQuery: Boolean = false
    ) : MediaSource {
        override val id = "test-source"
        override val displayName = "Test source"
        val receivedQueries = mutableListOf<CatalogQuery>()
        val searchCalls: Int
            get() = receivedQueries.size

        override suspend fun search(query: CatalogQuery): CatalogPage {
            receivedQueries += query
            val queryText = query.text
            if (returnEmptyForTextQuery && !queryText.isNullOrBlank()) {
                return CatalogPage(emptyList(), query.page, false)
            }

            val matches = catalog.filter { item ->
                queryText.isNullOrBlank() ||
                    item.title.contains(queryText, ignoreCase = true)
            }
            val startIndex = (query.page - 1) * query.pageSize
            val pageItems = matches.drop(startIndex).take(query.pageSize)

            return CatalogPage(
                items = pageItems,
                page = query.page,
                hasMore = startIndex + pageItems.size < matches.size
            )
        }

        override suspend fun getDetails(item: CatalogItem): MediaDetails? = null
    }
}
