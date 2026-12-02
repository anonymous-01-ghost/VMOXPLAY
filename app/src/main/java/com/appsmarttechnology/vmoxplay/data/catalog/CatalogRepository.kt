package com.appsmarttechnology.vmoxplay.data.catalog

import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle

/**
 * Data boundary consumed by the VMOX PLAY UI.
 * A future provider can implement this contract without coupling screens to its source.
 */
interface CatalogRepository {
    fun getCatalog(): List<CatalogTitle>
}
