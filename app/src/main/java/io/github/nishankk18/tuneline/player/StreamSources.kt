package io.github.nishankk18.tuneline.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import io.github.nishankk18.tuneline.core.net.DEFAULT_USER_AGENT
import io.github.nishankk18.tuneline.provider.PlayableStream
import okhttp3.OkHttpClient

/** Builds the Media3 source for a provider stream; shared by the main player and multi-view. */
@OptIn(UnstableApi::class)
object StreamSources {
    /** "hls", "dash" or "progressive" from the stream's hint and URL. */
    fun guessFormat(stream: PlayableStream): String {
        val path = Uri.parse(stream.url).path.orEmpty().lowercase()
        return when {
            stream.format == "hls" || path.endsWith(".m3u8") || path.endsWith(".m3u") -> "hls"
            stream.format == "dash" || path.endsWith(".mpd") -> "dash"
            else -> "progressive"
        }
    }

    fun build(context: Context, http: OkHttpClient, stream: PlayableStream, format: String, listener: TransferListener? = null): MediaSource {
        val headers = stream.headers.filterKeys { !it.equals("User-Agent", true) }
        val httpDs = OkHttpDataSource.Factory(http)
            .setTransferListener(listener)
            .setUserAgent(stream.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: DEFAULT_USER_AGENT)
            .setDefaultRequestProperties(headers)
        // DefaultDataSource adds file:// and content:// on top of HTTP (local test files, USB media).
        val ds = DefaultDataSource.Factory(context, httpDs)
        val uri = Uri.parse(stream.url)
        val item = MediaItem.Builder().setUri(uri).apply {
            when (format) {
                "hls" -> setMimeType(MimeTypes.APPLICATION_M3U8)
                "dash" -> setMimeType(MimeTypes.APPLICATION_MPD)
            }
        }.build()
        return when (format) {
            "hls" -> HlsMediaSource.Factory(ds).setAllowChunklessPreparation(true).createMediaSource(item)
            "dash" -> DashMediaSource.Factory(ds).createMediaSource(item)
            else -> ProgressiveMediaSource.Factory(ds, extractors()).createMediaSource(item)
        }
    }

    fun extractors(): DefaultExtractorsFactory = DefaultExtractorsFactory()
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)
        .setConstantBitrateSeekingEnabled(true)
        .setConstantBitrateSeekingAlwaysEnabled(true)
}
