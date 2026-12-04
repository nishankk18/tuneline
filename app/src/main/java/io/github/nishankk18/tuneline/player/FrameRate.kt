package io.github.nishankk18.tuneline.player

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/** Frame rates broadcasts and films actually use. */
private val STANDARD_RATES = floatArrayOf(23.976f, 24f, 25f, 29.97f, 30f, 48f, 50f, 59.94f, 60f)

/**
 * Works out a video's frame rate from the timestamps of the frames being shown. Live MPEG-TS
 * streams rarely declare one, but matching the TV's refresh rate needs it. Not thread-safe:
 * feed it from the playback thread only.
 */
class FrameRateEstimator {
    private val deltas = LongArray(WINDOW)
    private var count = 0
    private var last = Long.MIN_VALUE
    private var result: Float? = null

    /** The frame rate (snapped to a standard one) once it's clear, else null. */
    fun onFrame(presentationTimeUs: Long): Float? {
        val prev = last
        last = presentationTimeUs
        if (prev == Long.MIN_VALUE) return result
        val d = presentationTimeUs - prev
        // A seek, a stream switch or a gap: start over.
        if (d <= 0 || d > MAX_DELTA_US) {
            count = 0
            return result
        }
        deltas[count % WINDOW] = d
        count++
        if (count >= WINDOW && count % WINDOW == 0) estimate(deltas)?.let { result = it }
        return result
    }

    fun reset() {
        count = 0
        last = Long.MIN_VALUE
        result = null
    }

    companion object {
        private const val WINDOW = 48
        private const val MAX_DELTA_US = 200_000L

        /** Mean frame interval after dropping outliers (repeated or skipped frames), as a snapped rate. */
        fun estimate(deltasUs: LongArray): Float? {
            val sorted = deltasUs.sorted()
            val median = sorted[sorted.size / 2]
            val kept = sorted.filter { abs(it - median) <= median / 4 }
            if (kept.size < sorted.size / 2) return null
            return snap((1_000_000.0 / kept.average()).toFloat())
        }

        /** The standard rate within 0.6% of [fps] (23.98 → 23.976), or null for odd or variable rates. */
        fun snap(fps: Float): Float? = STANDARD_RATES.minBy { abs(it - fps) }.takeIf { abs(it - fps) / it <= 0.006f }

        fun label(fps: Float): String = if (abs(fps - fps.roundToInt()) < 0.01f) "${fps.roundToInt()} fps" else "%.2f fps".format(fps)
    }
}

/** Picking a TV refresh rate for a frame rate (kept free of Android types so it can be unit tested). */
object FrameRateMatch {
    data class Mode(val id: Int, val refreshRate: Float)

    /**
     * The mode whose refresh rate is a whole multiple of [fps] (50 Hz for 25 fps, 23.976/24 Hz for
     * films), preferring exact matches: [currentId] itself when it already fits (no needless
     * switch), else the highest such rate. Null when nothing fits.
     */
    fun choose(fps: Float, modes: List<Mode>, currentId: Int): Mode? {
        if (fps < 10f || fps > 125f) return null
        fun error(m: Mode): Float {
            val k = (m.refreshRate / fps).roundToInt().coerceAtLeast(1)
            return abs(m.refreshRate - k * fps) / m.refreshRate
        }
        val exact = modes.filter { error(it) <= 0.0005f }
        val good = exact.ifEmpty { modes.filter { error(it) <= 0.002f } }
        if (good.isEmpty()) return null
        return good.firstOrNull { it.id == currentId } ?: good.maxBy { it.refreshRate }
    }
}

/** What the TV's refresh rate should follow (see MainActivity). */
sealed interface RefreshTarget {
    /** Nothing is playing: back to the TV's own rate after a pause. */
    data object Idle : RefreshTarget
    /** A stream is starting and its frame rate isn't known yet: keep whatever is set. */
    data object Hold : RefreshTarget
    data class Video(val fps: Float) : RefreshTarget
}

/**
 * Switches the TV's refresh rate to suit the video, like TiviMate's and Kodi's auto frame rate:
 * films play at 24 Hz and 25/50 fps channels at 50 Hz instead of juddering at 60 Hz. Only the
 * refresh rate changes, never the resolution. Most TVs blank for a second or two when it switches.
 */
class DisplayModeSwitcher(private val activity: Activity) {
    private var requested = 0

    fun match(fps: Float) {
        val display = display() ?: return
        val current = display.mode
        val modes = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .map { FrameRateMatch.Mode(it.modeId, it.refreshRate) }
        // Pinning the current mode when it already fits also covers a reset still in flight, which
        // would otherwise drop the TV to its default rate under this video.
        val pick = FrameRateMatch.choose(fps, modes, current.modeId) ?: return
        if (pick.id != requested) set(pick.id)
    }

    /** Back to the TV's own setting. */
    fun reset() {
        if (requested != 0) set(0)
    }

    private fun set(modeId: Int) {
        requested = modeId
        val window = activity.window
        window.attributes = window.attributes.also { it.preferredDisplayModeId = modeId }
    }

    private fun display(): Display? =
        if (Build.VERSION.SDK_INT >= 30) activity.display else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
}
