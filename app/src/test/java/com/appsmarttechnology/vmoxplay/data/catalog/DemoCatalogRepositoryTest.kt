package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.demo.DemoCatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DemoCatalogRepositoryTest {
    @Test
    fun repositoryReturnsDemoCatalog() {
        val catalog = DemoCatalogRepository().getCatalog()
        assertEquals(8, catalog.size)
        assertFalse(catalog.any { it.name.isBlank() })
    }

    @Test
    fun everyCatalogEntryHasUniqueId() {
        val ids = DemoCatalogRepository().getCatalog().map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }
}
