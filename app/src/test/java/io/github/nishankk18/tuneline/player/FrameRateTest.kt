package io.github.nishankk18.tuneline.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRateTest {
    /** Feeds [frames] frames spaced by [intervalUs] (fractional intervals rounded like a 90 kHz clock would). */
    private fun estimate(intervalUs: Double, frames: Int = 200, skipEvery: Int = 0): Float? {
        val e = FrameRateEstimator()
        var result: Float? = null
        var t = 0.0
        for (i in 0 until frames) {
            // A dropped frame now and then doubles one interval; the estimate must ignore it.
            if (skipEvery > 0 && i > 0 && i % skipEvery == 0) t += intervalUs
            result = e.onFrame(t.toLong())
            t += intervalUs
        }
        return result
    }

    @Test
    fun estimatesBroadcastAndFilmRates() {
        assertEquals(25f, estimate(40_000.0))
        assertEquals(50f, estimate(20_000.0))
        assertEquals(23.976f, estimate(1_000_000 / 23.976))
        assertEquals(24f, estimate(1_000_000 / 24.0))
        assertEquals(29.97f, estimate(1_000_000 / 29.97))
        assertEquals(59.94f, estimate(1_000_000 / 59.94))
        assertEquals(25f, estimate(40_000.0, skipEvery = 17))
    }

    @Test
    fun needsEnoughFramesAndStartsOverAfterAJump() {
        assertNull(estimate(40_000.0, frames = 20))
        val e = FrameRateEstimator()
        for (i in 0 until 100) e.onFrame(i * 40_000L)
        assertEquals(25f, e.onFrame(100 * 40_000L))
        e.reset()
        assertNull(e.onFrame(0))
    }

    @Test
    fun snapsOnlyCloseRates() {
        assertEquals(23.976f, FrameRateEstimator.snap(23.98f))
        assertEquals(25f, FrameRateEstimator.snap(25.06f))
        assertNull(FrameRateEstimator.snap(27.5f))
        assertNull(FrameRateEstimator.snap(15f))
    }

    @Test
    fun labels() {
        assertEquals("25 fps", FrameRateEstimator.label(25f))
        assertEquals("23.98 fps", FrameRateEstimator.label(23.976f))
        assertEquals("59.94 fps", FrameRateEstimator.label(59.94f))
    }

    private val tv = listOf(
        FrameRateMatch.Mode(1, 60f), FrameRateMatch.Mode(2, 59.94f), FrameRateMatch.Mode(3, 50f),
        FrameRateMatch.Mode(4, 30f), FrameRateMatch.Mode(5, 29.97f), FrameRateMatch.Mode(6, 25f),
        FrameRateMatch.Mode(7, 24f), FrameRateMatch.Mode(8, 23.976f),
    )

    @Test
    fun picksAWholeMultipleOfTheFrameRate() {
        assertEquals(3, FrameRateMatch.choose(25f, tv, currentId = 1)?.id) // 50 Hz, not 25
        assertEquals(3, FrameRateMatch.choose(50f, tv, currentId = 1)?.id)
        assertEquals(8, FrameRateMatch.choose(23.976f, tv, currentId = 1)?.id)
        assertEquals(7, FrameRateMatch.choose(24f, tv, currentId = 1)?.id)
        assertEquals(2, FrameRateMatch.choose(29.97f, tv, currentId = 1)?.id) // 59.94, not 60
        assertEquals(1, FrameRateMatch.choose(30f, tv, currentId = 3)?.id) // from 50 Hz back to 60
    }

    @Test
    fun keepsTheCurrentModeWhenItFitsAndGivesUpWhenNothingDoes() {
        assertEquals(1, FrameRateMatch.choose(30f, tv, currentId = 1)?.id) // 60 Hz already fits 30 fps
        assertEquals(6, FrameRateMatch.choose(25f, tv, currentId = 6)?.id) // 25 Hz fits; no switch to 50
        assertNull(FrameRateMatch.choose(25f, listOf(FrameRateMatch.Mode(1, 60f)), currentId = 1))
        assertNull(FrameRateMatch.choose(0f, tv, currentId = 1))
    }

    @Test
    fun filmFallsBackTo24HzWhenTheTvHasNo23976() {
        val noNtscFilm = tv.filter { it.id != 8 }
        assertEquals(7, FrameRateMatch.choose(23.976f, noNtscFilm, currentId = 1)?.id)
    }
}
