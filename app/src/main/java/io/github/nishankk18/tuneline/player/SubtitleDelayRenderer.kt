package io.github.nishankk18.tuneline.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener

/** Shared, thread-safe subtitle offset. Positive = subtitles appear later, negative = earlier. */
class SubtitleDelay {
    @Volatile var offsetUs: Long = 0
}

/**
 * Shifts the clock the text renderer sees, which moves every cue by [SubtitleDelay.offsetUs].
 * Works for embedded and sidecar subtitles because cues are resolved against the render position.
 */
@OptIn(UnstableApi::class)
internal class DelayedTextRenderer(delegate: Renderer, private val delay: SubtitleDelay) : ForwardingRenderer(delegate) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        super.render((positionUs - delay.offsetUs).coerceAtLeast(0), elapsedRealtimeUs)
    }
}

@OptIn(UnstableApi::class)
class IptvRenderersFactory(
    context: Context,
    private val delay: SubtitleDelay,
    private val preferSoftwareVideo: Boolean = false,
) : DefaultRenderersFactory(context) {
    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val built = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, built)
        built.mapTo(out) { DelayedTextRenderer(it, delay) }
    }

    /**
     * "Prefer FFmpeg" is meant for audio only. For video, the FFmpeg extension's renderer is a stub
     * in this Media3 line (it supports no format), so a channel switched to "software" gets
     * Android's own software codecs (c2.android.*) ahead of the hardware ones instead.
     */
    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        val mode = if (extensionRendererMode == EXTENSION_RENDERER_MODE_PREFER) EXTENSION_RENDERER_MODE_ON else extensionRendererMode
        val selector = if (preferSoftwareVideo) softwareFirst(mediaCodecSelector) else mediaCodecSelector
        super.buildVideoRenderers(context, mode, selector, enableDecoderFallback, eventHandler, eventListener, allowedVideoJoiningTimeMs, out)
    }
}

/** Google's software codecs first, then other software-only ones, then hardware (still a fallback). */
@OptIn(UnstableApi::class)
private fun softwareFirst(base: MediaCodecSelector) = MediaCodecSelector { mime, secure, tunneling ->
    base.getDecoderInfos(mime, secure, tunneling).sortedBy(::softwareRank)
}

@OptIn(UnstableApi::class)
internal fun softwareRank(info: MediaCodecInfo): Int = when {
    isSoftwareDecoderName(info.name) -> 0
    info.softwareOnly -> 1
    else -> 2
}

internal fun isSoftwareDecoderName(name: String?) =
    name != null && (name.startsWith("c2.android.") || name.startsWith("OMX.google.") || name.startsWith("c2.google."))
