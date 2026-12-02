package com.appsmarttechnology.vmoxplay.data.demo

import com.appsmarttechnology.vmoxplay.data.catalog.CatalogRepository
import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle

class DemoCatalogRepository : CatalogRepository {
    override fun getCatalog(): List<CatalogTitle> = demoCatalog
}
