package com.appsmarttechnology.vmoxplay.data.demo

import com.appsmarttechnology.vmoxplay.data.model.Season
import com.appsmarttechnology.vmoxplay.data.series.SeriesRepository

class DemoSeriesRepository : SeriesRepository {
    override fun getSeasons(seriesId: String): List<Season> =
        demoSeriesSeasons[seriesId].orEmpty()
}
