package com.appsmarttechnology.vmoxplay.data.series

import com.appsmarttechnology.vmoxplay.data.model.Season

interface SeriesRepository {
    fun getSeasons(seriesId: String): List<Season>
}
