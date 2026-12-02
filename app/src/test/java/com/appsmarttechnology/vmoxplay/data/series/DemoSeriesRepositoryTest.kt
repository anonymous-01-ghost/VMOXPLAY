package com.appsmarttechnology.vmoxplay.data.series

import com.appsmarttechnology.vmoxplay.data.demo.DemoSeriesRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoSeriesRepositoryTest {
    @Test
    fun knownSeriesReturnSeasons() {
        val seasons = DemoSeriesRepository().getSeasons("orbita-final")
        assertEquals(2, seasons.size)
        assertEquals(4, seasons.first().episodes.size)
    }

    @Test
    fun unknownSeriesReturnsEmptyList() {
        assertTrue(DemoSeriesRepository().getSeasons("unknown-series").isEmpty())
    }
}
