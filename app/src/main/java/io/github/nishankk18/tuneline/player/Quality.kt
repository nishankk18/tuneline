package io.github.nishankk18.tuneline.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter

/** How streams that come in several qualities (most HLS) pick one. */
enum class VideoQuality(val label: String, val short: String, val hint: String) {
    BEST(
        "Best for your connection", "Best",
        "Starts at the highest quality and steps down only if your connection can't keep up",
    ),
    HIGHEST(
        "Always the highest", "Highest",
        "Never steps down, up to 4K on a 4K TV. Can stall if your provider or internet is slow",
    ),
}

/**
 * Quality setup shared by every player. Out of the box ExoPlayer guesses a few Mbps for a new
 * connection, so adaptive streams start at 360p–720p and take 10+ seconds to sharpen; here they
 * start at the top and only step down once a real measurement says the connection is too slow.
 */
@OptIn(UnstableApi::class)
object Quality {
    /** Enough for 1080p and most 4K variants (after the 80% safety margin below). */
    private const val INITIAL_ESTIMATE_BPS = 25_000_000L

    @Volatile private var meter: DefaultBandwidthMeter? = null

    /** One meter for the whole app, so what one stream learned about the connection carries over to the next. */
    fun bandwidthMeter(context: Context): DefaultBandwidthMeter =
        meter ?: synchronized(this) {
            meter ?: DefaultBandwidthMeter.Builder(context.applicationContext)
                .setInitialBitrateEstimate(INITIAL_ESTIMATE_BPS)
                .build()
                .also { meter = it }
        }

    /**
     * Steps up after 5 s of buffer (default 10 s) and uses 80% of the measured bandwidth (default
     * 70%), so the picture sharpens sooner and stays sharp on a good connection.
     */
    fun trackSelector(context: Context) = DefaultTrackSelector(
        context,
        AdaptiveTrackSelection.Factory(
            /* minDurationForQualityIncreaseMs = */ 5_000,
            /* maxDurationForQualityDecreaseMs = */ AdaptiveTrackSelection.DEFAULT_MAX_DURATION_FOR_QUALITY_DECREASE_MS,
            /* minDurationToRetainAfterDiscardMs = */ AdaptiveTrackSelection.DEFAULT_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS,
            /* bandwidthFraction = */ 0.8f,
        ),
    )
}
