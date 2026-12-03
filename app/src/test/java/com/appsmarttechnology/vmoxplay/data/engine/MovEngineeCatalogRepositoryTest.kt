package com.appsmarttechnology.vmoxplay.data.engine

import com.vmox.enginee.model.CatalogItem
import com.vmox.enginee.model.MediaKind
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
}
