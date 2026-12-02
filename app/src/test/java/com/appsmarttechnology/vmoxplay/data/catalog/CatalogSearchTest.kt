package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.demo.demoCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSearchTest {
    @Test
    fun blankQueryReturnsWholeCatalog() {
        assertEquals(demoCatalog, CatalogSearch.search(demoCatalog, "   "))
    }

    @Test
    fun titleSearchIsCaseInsensitive() {
        val results = CatalogSearch.search(demoCatalog, "INTERESTELAR")
        assertEquals(listOf("interestelar"), results.map { it.id })
    }

    @Test
    fun genreSearchFindsAllScienceFictionTitles() {
        val results = CatalogSearch.search(demoCatalog, "ciencia ficción")
        assertEquals(3, results.size)
    }

    @Test
    fun typeSearchFindsOnlySeries() {
        val results = CatalogSearch.search(demoCatalog, "serie")
        assertEquals(3, results.size)
        assertTrue(results.all { it.type == "Serie" })
    }

    @Test
    fun yearSearchFindsMatchingTitles() {
        val results = CatalogSearch.search(demoCatalog, "2025")
        assertEquals(2, results.size)
    }
}
