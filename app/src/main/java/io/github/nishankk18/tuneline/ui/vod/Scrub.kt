package io.github.nishankk18.tuneline.ui.vod

import io.github.nishankk18.tuneline.ui.components.formatDuration
import kotlin.math.abs

/**
 * Moving along the player's timeline with ◀/▶. A tap moves the marker 10 s (30 s for ⏪/⏩);
 * holding moves it continuously, faster the longer the key is held and scaled to the video's
 * length, so a 2-hour film can be crossed in about 15 seconds while a short episode stays
 * precise. The video only jumps once, when the keys go quiet.
 */
object Scrub {
    const val TAP_MS = 10_000L
    const val COARSE_TAP_MS = 30_000L

    /** Video time (ms) covered per second of holding, after [heldMs] of holding. */
    fun speed(heldMs: Long, durationMs: Long): Long = when {
        heldMs < 1_500 -> maxOf(30_000L, durationMs / 120)
        heldMs < 3_000 -> maxOf(60_000L, durationMs / 40)
        else -> maxOf(180_000L, durationMs / 15)
    }

    /**
     * How far one key event moves the marker: a tap ([repeatCount] 0) moves a fixed step; a held
     * key moves by speed × time since the previous event, clamped so a stall can't leap ahead.
     */
    fun step(repeatCount: Int, heldMs: Long, sinceLastMs: Long, durationMs: Long, coarse: Boolean = false): Long =
        if (repeatCount == 0) (if (coarse) COARSE_TAP_MS else TAP_MS)
        else speed(heldMs, durationMs) * sinceLastMs.coerceIn(16, 250) / 1000

    /** The marker's new position, kept inside the video and off its last 2 s (which would end it). */
    fun move(from: Long, direction: Int, step: Long, durationMs: Long): Long =
        (from + direction * step).coerceIn(0, (durationMs - 2_000).coerceAtLeast(0))

    /** "+12:30" or "−0:40". */
    fun delta(ms: Long): String = (if (ms >= 0) "+" else "−") + formatDuration(abs(ms))
}
