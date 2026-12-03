package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSearchTest {
    private val testCatalog = listOf(
        CatalogTitle("duna-2", "Duna: Parte Dos", "2024", "Ciencia ficción", "8.5", "Película", 0L, 0L, "D", "Synopsis"),
        CatalogTitle("interestelar", "Interestelar", "2014", "Ciencia ficción", "8.7", "Película", 0L, 0L, "I", "Synopsis"),
        CatalogTitle("orbita-final", "Órbita final", "2025", "Acción", "7.9", "Serie", 0L, 0L, "O", "Synopsis"),
        CatalogTitle("codigo-nebula", "Código Nébula", "2026", "Ciencia ficción", "8.1", "Serie", 0L, 0L, "N", "Synopsis"),
        CatalogTitle("norte-sur", "Norte y Sur", "2024", "Drama", "7.6", "Serie", 0L, 0L, "N", "Synopsis")
    )

    @Test
    fun blankQueryReturnsWholeCatalog() {
        assertEquals(testCatalog, CatalogSearch.search(testCatalog, "   "))
    }

    @Test
    fun titleSearchIsCaseInsensitive() {
        val results = CatalogSearch.search(testCatalog, "INTERESTELAR")
        assertEquals(listOf("interestelar"), results.map { it.id })
    }

    @Test
    fun genreSearchFindsAllScienceFictionTitles() {
        val results = CatalogSearch.search(testCatalog, "ciencia ficción")
        assertEquals(3, results.size)
    }

    @Test
    fun typeSearchFindsOnlySeries() {
        val results = CatalogSearch.search(testCatalog, "serie")
        assertEquals(3, results.size)
        assertTrue(results.all { it.type == "Serie" })
    }

    @Test
    fun yearSearchFindsMatchingTitles() {
        val results = CatalogSearch.search(testCatalog, "2025")
        assertEquals(1, results.size)
    }
}
