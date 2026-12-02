package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.demo.demoCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogFiltersTest {
    @Test
    fun todoReturnsCompleteCatalog() {
        assertEquals(demoCatalog.size, CatalogFilters.filterByCategory(demoCatalog, "Todo").size)
    }

    @Test
    fun seriesCategoryOnlyReturnsSeries() {
        val results = CatalogFilters.filterByCategory(demoCatalog, "Series")
        assertEquals(3, results.size)
        assertTrue(results.all { it.type == "Serie" })
    }

    @Test
    fun moviesCategoryOnlyReturnsMovies() {
        val results = CatalogFilters.filterByCategory(demoCatalog, "Películas")
        assertEquals(5, results.size)
        assertTrue(results.all { it.type == "Película" })
    }

    @Test
    fun genreFilterIsCaseInsensitive() {
        val results = CatalogFilters.filterByCategory(demoCatalog, "ciencia ficción")
        assertEquals(3, results.size)
        assertTrue(results.all { it.genre == "Ciencia ficción" })
    }
}
