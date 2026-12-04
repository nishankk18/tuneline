package io.github.nishankk18.tuneline.ui.vod

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubTest {
    private val film = 2 * 3_600_000L
    private val episode = 22 * 60_000L

    @Test
    fun tapsMoveFixedSteps() {
        assertEquals(10_000L, Scrub.step(repeatCount = 0, heldMs = 0, sinceLastMs = 0, durationMs = film))
        assertEquals(30_000L, Scrub.step(repeatCount = 0, heldMs = 0, sinceLastMs = 0, durationMs = film, coarse = true))
    }

    @Test
    fun holdingSpeedsUp() {
        // Key repeats come about every 50 ms.
        val early = Scrub.step(5, heldMs = 1_000, sinceLastMs = 50, durationMs = film)
        val middle = Scrub.step(30, heldMs = 2_000, sinceLastMs = 50, durationMs = film)
        val late = Scrub.step(80, heldMs = 5_000, sinceLastMs = 50, durationMs = film)
        assertTrue(early < middle && middle < late)
        // A 2-hour film: 1 min per second at first, 8 min per second at full speed.
        assertEquals(60_000L, Scrub.speed(1_000, film))
        assertEquals(480_000L, Scrub.speed(5_000, film))
        // Short episodes stay precise: never under 30 s per second at first.
        assertEquals(30_000L, Scrub.speed(500, episode))
    }

    @Test
    fun aStallCannotLeapAhead() {
        assertEquals(Scrub.speed(5_000, film) * 250 / 1000, Scrub.step(10, heldMs = 5_000, sinceLastMs = 5_000, durationMs = film))
    }

    @Test
    fun theMarkerStaysInsideTheVideo() {
        assertEquals(0L, Scrub.move(5_000, -1, 10_000, film))
        assertEquals(film - 2_000, Scrub.move(film - 1_000, 1, 10_000, film))
        assertEquals(70_000L, Scrub.move(60_000, 1, 10_000, film))
    }

    @Test
    fun jumpLabels() {
        assertEquals("+12:30", Scrub.delta(750_000))
        assertEquals("−0:40", Scrub.delta(-40_000))
        assertEquals("+1:05:00", Scrub.delta(3_900_000))
    }
}
