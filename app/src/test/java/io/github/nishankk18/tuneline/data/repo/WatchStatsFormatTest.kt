package io.github.nishankk18.tuneline.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchStatsFormatTest {
    @Test
    fun formatsWatchTime() {
        assertEquals("0m", WatchStats.format(0))
        assertEquals("under a minute", WatchStats.format(45))
        assertEquals("1m", WatchStats.format(60))
        assertEquals("59m", WatchStats.format(59 * 60 + 59))
        assertEquals("1h", WatchStats.format(3600))
        assertEquals("2h 15m", WatchStats.format(2 * 3600 + 15 * 60 + 20))
        assertEquals("125h 1m", WatchStats.format(125 * 3600 + 60))
    }
}
