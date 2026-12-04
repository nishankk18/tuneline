package io.github.nishankk18.tuneline.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Format
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.BehindLiveWindowException
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import io.github.nishankk18.tuneline.core.net.DEFAULT_USER_AGENT
import io.github.nishankk18.tuneline.data.prefs.DecoderMode
import io.github.nishankk18.tuneline.provider.PlayableStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

enum class PlayKind { LIVE, CATCHUP, VOD }

/** What to play. [resolve] is called again on every retry because provider play links expire. */
class PlayRequest(
    val id: String,
    val kind: PlayKind,
    val title: String,
    val subtitle: String? = null,
    val startPositionMs: Long = 0,
    val keepAlive: (suspend () -> Unit)? = null,
    val keepAliveSec: Int = 0,
    /** Decode video with FFmpeg instead of the TV's hardware decoder (per-channel fix for bad streams). */
    val softwareVideo: Boolean = false,
    /** What this counts as in watch stats; null = not counted. */
    val stats: io.github.nishankk18.tuneline.data.repo.StatsTag? = null,
    val resolve: suspend () -> PlayableStream,
)

enum class PlayStatus { IDLE, LOADING, BUFFERING, PLAYING, PAUSED, ENDED, ERROR }

enum class AspectMode(val label: String, val hint: String) {
    FIT("Fit", "Whole picture, black bars if needed"),
    FILL("Stretch", "Stretch to fill the screen"),
    ZOOM("Zoom", "Fill the screen, crop the edges"),
    WIDE("16:9", "Force a 16:9 picture"),
    STANDARD("4:3", "Force a 4:3 picture"),
}

data class TrackOption(val label: String, val groupIndex: Int, val trackIndex: Int, val selected: Boolean, val height: Int = 0)

data class PlaybackState(
    val request: PlayRequest? = null,
    val status: PlayStatus = PlayStatus.IDLE,
    val error: String? = null,
    val videoSize: VideoSize = VideoSize.UNKNOWN,
    val videoInfo: String? = null,
    val audioTracks: List<TrackOption> = emptyList(),
    val textTracks: List<TrackOption> = emptyList(),
    val videoTracks: List<TrackOption> = emptyList(),
    /** True when no video quality override is set (adaptive). */
    val videoAuto: Boolean = true,
    val aspect: AspectMode = AspectMode.FIT,
    val subtitleDelayMs: Long = 0,
    val subtitleScale: Float = 1f,
    /** Extra bottom padding (fraction of height) so subtitles clear the player controls. */
    val subtitleLift: Float = 0f,
    val speed: Float = 1f,
    /** The error is showing but another attempt is already scheduled. */
    val retrying: Boolean = false,
    /** The hardware video decoder failed on a format a software decoder handles: suggest switching. */
    val softwareHint: Boolean = false,
    /** Name of the video decoder in use (e.g. c2.android.avc.decoder = software). */
    val videoDecoder: String? = null,
    /** The video's frame rate, declared or worked out from its frames; null until known. */
    val contentFps: Float? = null,
)

/** Remembers what the last HTTP response looked like, so a failed format sniff can pick the right fallback. */
@OptIn(UnstableApi::class)
private class ResponseProbe : TransferListener {
    @Volatile var contentType: String? = null
    @Volatile var finalPath: String? = null
    @Volatile var bytes: Long = 0

    fun reset() {
        contentType = null
        finalPath = null
        bytes = 0
    }

    val looksLikePlaylist: Boolean
        get() = contentType?.contains("mpegurl", true) == true || finalPath?.endsWith(".m3u8", true) == true

    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
        contentType = source.responseHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value?.firstOrNull()
        finalPath = source.uri?.path
        bytes = 0
    }
    override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
        bytes += bytesTransferred
    }
    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
}

/**
 * The one ExoPlayer for the whole app. Screens draw on top of its surface, so opening overlays
 * or the guide never interrupts playback. Created in onStart, released in onStop (TV decoders
 * are scarce and Google TV expects no background video).
 */
@OptIn(UnstableApi::class)
class PlayerController(
    private val context: Context,
    http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val http = http.newBuilder().readTimeout(30, TimeUnit.SECONDS).retryOnConnectionFailure(true).build()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player

    var decoderMode: DecoderMode = DecoderMode.ON
    var minBufferSec: Int = 15
    var videoQuality: VideoQuality = VideoQuality.BEST
        private set

    private val subtitleDelay = SubtitleDelay()
    private var loadJob: Job? = null
    private var keepAliveJob: Job? = null
    private var retryCount = 0
    private var forceHls = false
    private var forceProgressive = false
    /** The current request has shown at least one frame (failures after that retry quietly). */
    private var hasPlayed = false
    /** One decoder recovery per request: re-prepare, with FFmpeg audio if the audio decoder failed. */
    private var decoderRetried = false
    private var ffmpegAudio = false
    private var builtMode: DecoderMode? = null
    private var builtSoftwareVideo = false
    private var softwareVideo = false
    /** Track choices (preferred languages, subtitles off) carried over when the player is rebuilt. */
    private var trackPrefs: androidx.media3.common.TrackSelectionParameters? = null
    private val probe = ResponseProbe()
    private var currentStream: PlayableStream? = null
    /** Request to resume after the activity comes back to the foreground. */
    private var suspended: Pair<PlayRequest, Long>? = null

    /** Frame rate from the frames being shown; touched on the playback thread only. */
    private val fpsEstimator = FrameRateEstimator()
    /** Bumped on the main thread for every new request. */
    @Volatile private var fpsGeneration = 0
    /**
     * The request whose source the playback thread is on. Set by a player message queued right
     * after setMediaSource, so the old stream's last frames (it keeps rendering until stopped)
     * never count for the new one. Playback thread only.
     */
    @Volatile private var fpsSourceGeneration = -1
    @Volatile private var fpsSent: Float? = null

    private val frameListener = VideoFrameMetadataListener { presentationTimeUs, _, format, _ ->
        val gen = fpsGeneration
        if (fpsSourceGeneration != gen) return@VideoFrameMetadataListener
        val declared = format.frameRate.takeIf { it > 0f }?.let { FrameRateEstimator.snap(it) ?: it }
        val fps = declared ?: fpsEstimator.onFrame(presentationTimeUs) ?: return@VideoFrameMetadataListener
        if (fps != fpsSent) {
            fpsSent = fps
            scope.launch {
                if (fpsGeneration != gen) return@launch
                _state.update { it.copy(contentFps = fps) }
                publish()
            }
        }
    }

    /** setMediaSource has run for the current request; until then the player still shows the old one. */
    private var sourceReady = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            publish()
            if (playbackState == Player.STATE_ENDED) liveEnded()
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) = publish()
        override fun onVideoSizeChanged(videoSize: VideoSize) = publish()
        override fun onTracksChanged(tracks: Tracks) = publish()
        override fun onPlayerError(error: PlaybackException) = handleError(error)
    }

    fun ensurePlayer(): ExoPlayer {
        val mode = if (ffmpegAudio) DecoderMode.PREFER else decoderMode
        _player.value?.let { if (builtMode == mode && builtSoftwareVideo == softwareVideo) return it else releaseExo() }
        builtMode = mode
        builtSoftwareVideo = softwareVideo
        val renderers = IptvRenderersFactory(context, subtitleDelay, preferSoftwareVideo = softwareVideo)
            .setExtensionRendererMode(
                when (mode) {
                    DecoderMode.ON -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                    DecoderMode.PREFER -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                    DecoderMode.OFF -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                }
            )
            .setEnableDecoderFallback(true)
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBufferSec.coerceIn(2, 60) * 1000, 50_000, 1_000, 2_500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val p = ExoPlayer.Builder(context, renderers)
            .setTrackSelector(Quality.trackSelector(context))
            .setBandwidthMeter(Quality.bandwidthMeter(context))
            .setLoadControl(load)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .build()
        // Saved defaults first; choices made during this session (kept across rebuilds) win.
        p.trackSelectionParameters = (trackPrefs ?: applyLanguageDefaults(p.trackSelectionParameters.buildUpon()).build())
            .buildUpon()
            .setForceHighestSupportedBitrate(videoQuality == VideoQuality.HIGHEST)
            .build()
        p.addListener(listener)
        p.setVideoFrameMetadataListener(frameListener)
        p.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                Log.i(TAG, "video decoder: $decoderName")
                _state.update { it.copy(videoDecoder = decoderName) }
                publish()
            }
        })
        p.setPlaybackSpeed(_state.value.speed)
        if (io.github.nishankk18.tuneline.BuildConfig.DEBUG) p.addAnalyticsListener(androidx.media3.exoplayer.util.EventLogger())
        _player.value = p
        return p
    }

    /** Recreates the player so decoder/buffer settings take effect. */
    fun rebuild() {
        val req = _state.value.request
        val pos = _player.value?.currentPosition ?: 0
        releasePlayer()
        if (req != null) play(req, if (req.kind == PlayKind.LIVE) 0 else pos)
    }

    fun play(request: PlayRequest, startOverrideMs: Long? = null, debounceMs: Long = 0) {
        if (io.github.nishankk18.tuneline.BuildConfig.DEBUG) Log.d(TAG, "play(${request.id})")
        loadJob?.cancel()
        keepAliveJob?.cancel()
        retryCount = 0
        forceHls = false
        forceProgressive = false
        hasPlayed = false
        decoderRetried = false
        ffmpegAudio = false
        val start = startOverrideMs ?: request.startPositionMs
        fpsGeneration++
        sourceReady = false
        val sameContent = _state.value.request?.id == request.id
        if (!sameContent) subtitleDelay.offsetUs = 0
        _state.update {
            it.copy(
                request = request, status = PlayStatus.LOADING, error = null, retrying = false, softwareHint = false, videoDecoder = null, videoInfo = null, contentFps = null,
                audioTracks = emptyList(), textTracks = emptyList(), videoTracks = emptyList(),
                subtitleDelayMs = if (sameContent) it.subtitleDelayMs else 0,
                speed = if (sameContent) it.speed else 1f,
            )
        }
        if (!sameContent) _player.value?.setPlaybackSpeed(1f)
        loadJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            // Single-connection accounts: stop the old stream before asking for a new link.
            _player.value?.stop()
            load(request, start)
        }
    }

    private suspend fun load(request: PlayRequest, startMs: Long) {
        val stream = try {
            request.resolve()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "resolve failed", e)
            onFailure(request, e.message ?: "Could not get the stream link")
            return
        }
        currentStream = stream
        probe.reset()
        softwareVideo = request.softwareVideo
        val p = ensurePlayer()
        p.setMediaSource(mediaSource(stream), if (stream.isLive) C.TIME_UNSET else startMs)
        startFrameRate(p)
        p.prepare()
        p.playWhenReady = true
        startKeepAlive(request)
    }

    /** Frame-rate tracking for the source just set: runs on the playback thread after the switch. */
    private fun startFrameRate(p: ExoPlayer) {
        sourceReady = true
        val gen = fpsGeneration
        p.createMessage { _, _ ->
            fpsSourceGeneration = gen
            fpsEstimator.reset()
            fpsSent = null
        }.send()
    }

    /**
     * A live stream "ends" when the server closes the connection (common with MPEG-TS). Reconnect
     * with a fresh link instead of freezing on the last frame.
     */
    private fun liveEnded() {
        val request = _state.value.request ?: return
        if (request.kind != PlayKind.LIVE || !sourceReady) return
        if (retryCount >= RETRY_DELAYS.size) {
            onFailure(request, "The channel stopped. Press OK to try again.")
            return
        }
        val wait = RETRY_DELAYS[retryCount++]
        Log.w(TAG, "live stream ended; reconnecting in ${wait}ms")
        _player.value?.stop()
        _state.update { it.copy(status = PlayStatus.BUFFERING, error = null, retrying = false) }
        loadJob?.cancel()
        loadJob = scope.launch {
            delay(wait)
            load(request, 0)
        }
    }

    private fun startKeepAlive(request: PlayRequest) {
        keepAliveJob?.cancel()
        val ka = request.keepAlive ?: return
        if (request.keepAliveSec <= 0) return
        keepAliveJob = scope.launch {
            while (isActive) {
                delay(request.keepAliveSec * 1000L)
                runCatching { ka() }
            }
        }
    }

    private fun mediaSource(stream: PlayableStream): MediaSource {
        val format = when {
            forceHls -> "hls"
            forceProgressive -> "progressive"
            else -> StreamSources.guessFormat(stream)
        }
        return StreamSources.build(context, http, stream, format, probe)
    }

    private fun handleError(error: PlaybackException) {
        // Zapping: until the new request's source is set, errors come from the previous stream (about
        // to be stopped); handling them would apply its format fallback to the new channel.
        if (!sourceReady) return
        val request = _state.value.request ?: return
        val p = _player.value ?: return
        Log.w(TAG, "playback error ${error.errorCodeName} (type=${probe.contentType}, bytes=${probe.bytes})", error)

        if (error.cause is BehindLiveWindowException || error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            p.seekToDefaultPosition()
            p.prepare()
            return
        }
        // The container guess was wrong: try the other one, but only when the response suggests it
        // could help. Otherwise a dead channel costs two full timeouts per attempt.
        val stream = currentStream
        if (isParsingError(error) && stream != null && !forceHls && !forceProgressive) {
            val askedHls = stream.format == "hls" || stream.url.contains(".m3u8")
            val switch = if (askedHls) !probe.looksLikePlaylist && probe.bytes > 0
            else probe.looksLikePlaylist || (probe.bytes > 0 && !hasMediaExtension(stream.url))
            if (switch) {
                if (askedHls) forceProgressive = true else forceHls = true
                p.setMediaSource(mediaSource(stream), if (stream.isLive) C.TIME_UNSET else p.currentPosition)
                startFrameRate(p)
                p.prepare()
                return
            }
        }
        val resumeAt = if (request.kind == PlayKind.LIVE) 0 else p.currentPosition
        // Decoders can fail for passing reasons (the system reclaimed the codec, a glitchy frame).
        // Try once more from the same spot; if it was the audio decoder, use FFmpeg audio this time.
        if (error.errorCode in 4000..4999 && !decoderRetried) {
            decoderRetried = true
            val failed = (error as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat
            if (failed?.sampleMimeType?.startsWith("audio/") == true && decoderMode != DecoderMode.PREFER) ffmpegAudio = true
            Log.w(TAG, "decoder failed (${failed?.sampleMimeType}); retrying${if (ffmpegAudio) " with FFmpeg audio" else ""}")
            _state.update { it.copy(status = PlayStatus.BUFFERING, error = null, retrying = false) }
            loadJob?.cancel()
            loadJob = scope.launch {
                // Leave the error callback before the player may be swapped for an FFmpeg-audio one.
                delay(300)
                load(request, resumeAt)
            }
            return
        }
        val message = describe(error, request.kind)
        // Decoder/format errors won't fix themselves; only network-ish failures are worth retrying.
        val retryable = error.errorCode !in 4000..4999
        if (retryable && retryCount < RETRY_DELAYS.size) {
            val wait = RETRY_DELAYS[retryCount++]
            // A live channel that never started is most likely down: say so now and keep trying
            // in the background. Hiccups mid-playback stay quiet behind the spinner.
            val showNow = request.kind == PlayKind.LIVE && !hasPlayed
            _state.update {
                if (showNow) it.copy(status = PlayStatus.ERROR, error = message, retrying = true)
                else it.copy(status = PlayStatus.BUFFERING, error = null, retrying = false)
            }
            loadJob?.cancel()
            loadJob = scope.launch {
                delay(wait)
                forceHls = false
                forceProgressive = false
                load(request, resumeAt) // Re-resolve: tokenised links expire.
            }
        } else {
            val failed = (error as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat
            val hint = error.errorCode in 4000..4999 && !request.softwareVideo && failed?.sampleMimeType?.startsWith("video/") == true &&
                failed.height <= 1088 && hasSoftwareDecoder(failed.sampleMimeType)
            onFailure(request, message, hint)
        }
    }

    private fun hasSoftwareDecoder(mime: String?): Boolean = mime != null && runCatching {
        androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfos(mime, false, false).any { softwareRank(it) < 2 }
    }.getOrDefault(false)

    private fun isParsingError(e: PlaybackException) =
        e.errorCode in 3001..3004 || generateSequence<Throwable>(e) { it.cause }.any { it is UnrecognizedInputFormatException }

    private fun hasMediaExtension(url: String): Boolean {
        val ext = Uri.parse(url).lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return ext in MEDIA_EXTENSIONS
    }

    private fun onFailure(request: PlayRequest, message: String, softwareHint: Boolean = false) {
        keepAliveJob?.cancel()
        _state.update {
            if (it.request === request) it.copy(status = PlayStatus.ERROR, error = message, retrying = false, softwareHint = softwareHint) else it
        }
    }

    private fun describe(e: PlaybackException, kind: PlayKind): String {
        val http = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        val what = if (kind == PlayKind.LIVE) "channel" else "video"
        return when {
            http != null -> when (http.responseCode) {
                401, 403 -> "Access denied by the server (${http.responseCode}). The account may be in use on another device or expired."
                404 -> "Stream not found (404)."
                458, 509 -> "Too many connections on this account (${http.responseCode})."
                in 500..599 -> "The provider's server had an error (${http.responseCode}). The $what may be down right now."
                else -> "Server error ${http.responseCode}."
            }
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Can't reach the stream server."
            isParsingError(e) -> when {
                probe.bytes == 0L -> "The server sent no video. The $what may be offline right now."
                probe.contentType?.startsWith("text/", true) == true -> "The server sent a message instead of video. The $what may be offline right now."
                else -> "This stream's format isn't supported."
            }
            e.errorCode in 4000..4999 -> {
                val f = (e as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat ?: _player.value?.videoFormat
                val audio = f?.sampleMimeType?.startsWith("audio/") == true
                val info = listOfNotNull(
                    if (audio) audioCodecName(f?.sampleMimeType, f?.codecs) else videoCodecName(f?.sampleMimeType),
                    f?.takeIf { it.width > 0 }?.let { "${it.width}×${it.height}" },
                    if (audio) channelLayout(f?.channelCount ?: 0) else null,
                    if (f?.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG || f?.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084) "HDR" else null,
                ).joinToString(" ")
                when {
                    audio -> "This device can't play this audio${if (info.isNotBlank()) " ($info)" else ""}."
                    info.isNotBlank() -> "This device can't decode this video ($info)."
                    else -> "This device can't decode this stream."
                }
            }
            else -> e.errorCodeName.removePrefix("ERROR_CODE_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
        }
    }

    fun retry() {
        val req = _state.value.request ?: return
        play(req, if (req.kind == PlayKind.LIVE) 0 else _player.value?.currentPosition ?: req.startPositionMs)
    }

    fun stop() {
        loadJob?.cancel()
        keepAliveJob?.cancel()
        sourceReady = false
        fpsGeneration++
        _player.value?.stop()
        _player.value?.clearMediaItems()
        subtitleDelay.offsetUs = 0
        _state.update { PlaybackState(aspect = it.aspect, subtitleScale = it.subtitleScale) }
    }

    fun togglePause() {
        val p = _player.value ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val p = _player.value ?: return
        val dur = p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        p.seekTo((p.currentPosition + deltaMs).coerceIn(0, dur))
    }

    fun seekTo(ms: Long) {
        _player.value?.seekTo(ms.coerceAtLeast(0))
    }

    val positionMs: Long get() = _player.value?.currentPosition ?: 0
    val durationMs: Long get() = _player.value?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0

    fun cycleAspect() = _state.update { it.copy(aspect = AspectMode.entries[(it.aspect.ordinal + 1) % AspectMode.entries.size]) }

    fun setAspect(mode: AspectMode) = _state.update { it.copy(aspect = mode) }

    /** Applies straight away to what's playing. */
    fun setVideoQuality(quality: VideoQuality) {
        videoQuality = quality
        _player.value?.let { p ->
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setForceHighestSupportedBitrate(quality == VideoQuality.HIGHEST)
                .build()
        }
    }

    /** Saved audio/subtitle preferences: audio null = stream default; subtitles null = default, "off", or a code. */
    private var langDefaults: Pair<String?, String?> = null to null

    fun setLanguageDefaults(audio: String?, subtitles: String?) {
        langDefaults = audio to subtitles
        _player.value?.let { p -> p.trackSelectionParameters = applyLanguageDefaults(p.trackSelectionParameters.buildUpon()).build() }
        trackPrefs = trackPrefs?.let { applyLanguageDefaults(it.buildUpon()).build() }
    }

    private fun applyLanguageDefaults(b: androidx.media3.common.TrackSelectionParameters.Builder): androidx.media3.common.TrackSelectionParameters.Builder {
        val (audio, subs) = langDefaults
        b.setPreferredAudioLanguage(audio)
        when (subs) {
            null -> b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(null)
            "off" -> b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            else -> b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(subs)
        }
        return b
    }

    fun selectAudio(option: TrackOption) {
        selectTrack(C.TRACK_TYPE_AUDIO, option)
        // Remember the language so the next episode/movie/channel starts with it.
        languageOf(option)?.let { lang ->
            _player.value?.let { p -> p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setPreferredAudioLanguage(lang).build() }
        }
    }

    private fun languageOf(option: TrackOption): String? =
        _player.value?.currentTracks?.groups?.getOrNull(option.groupIndex)?.getTrackFormat(option.trackIndex)?.language
            ?.takeIf { it.isNotBlank() && it != "und" }

    fun selectText(option: TrackOption?) {
        val p = _player.value ?: return
        if (option == null) {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setPreferredTextLanguage(null)
                .build()
        } else {
            selectTrack(C.TRACK_TYPE_TEXT, option)
            languageOf(option)?.let { lang ->
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setPreferredTextLanguage(lang).build()
            }
        }
    }

    /** null = Auto (adaptive). */
    fun selectVideo(option: TrackOption?) {
        val p = _player.value ?: return
        if (option == null) {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
        } else {
            selectTrack(C.TRACK_TYPE_VIDEO, option)
        }
    }

    fun setSubtitleDelay(ms: Long) {
        subtitleDelay.offsetUs = ms * 1000
        _state.update { it.copy(subtitleDelayMs = ms) }
    }

    fun setSubtitleScale(scale: Float) = _state.update { it.copy(subtitleScale = scale) }

    fun setSubtitleLift(fraction: Float) = _state.update { it.copy(subtitleLift = fraction) }

    fun setSpeed(speed: Float) {
        _player.value?.setPlaybackSpeed(speed)
        _state.update { it.copy(speed = speed) }
    }

    private fun selectTrack(type: Int, option: TrackOption) {
        val p = _player.value ?: return
        val group = p.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    /** Activity went to the background: free the decoder but remember what was playing. */
    fun onStop() {
        val req = _state.value.request
        val pos = _player.value?.currentPosition ?: 0
        suspended = req?.let { it to (if (it.kind == PlayKind.LIVE) 0 else pos) }
        fpsGeneration++
        releasePlayer()
        _state.update { it.copy(status = PlayStatus.IDLE, contentFps = null) }
    }

    fun onStart() {
        val (req, pos) = suspended ?: return
        suspended = null
        play(req, pos)
    }

    /** Drops the ExoPlayer instance only (keeps the load/keep-alive jobs), e.g. to switch decoders. */
    private fun releaseExo() {
        _player.value?.let {
            trackPrefs = it.trackSelectionParameters.buildUpon().clearOverrides().build()
            it.removeListener(listener)
            it.release()
        }
        _player.value = null
    }

    private fun releasePlayer() {
        loadJob?.cancel()
        keepAliveJob?.cancel()
        _player.value?.let {
            trackPrefs = it.trackSelectionParameters.buildUpon().clearOverrides().build()
            it.removeListener(listener)
            it.release()
        }
        _player.value = null
    }

    private fun publish() {
        val p = _player.value ?: return
        val status = when {
            // Until the new request's source is set, the player still reports the previous stream.
            !sourceReady -> _state.value.status
            p.playerError != null -> _state.value.status // handleError owns error/retry state
            p.playbackState == Player.STATE_BUFFERING -> PlayStatus.BUFFERING
            p.playbackState == Player.STATE_ENDED -> PlayStatus.ENDED
            p.isPlaying -> PlayStatus.PLAYING
            p.playbackState == Player.STATE_READY -> PlayStatus.PAUSED
            else -> _state.value.status
        }
        if (status == PlayStatus.PLAYING) {
            retryCount = 0
            hasPlayed = true
        }
        val audio = ArrayList<TrackOption>()
        val text = ArrayList<TrackOption>()
        val video = ArrayList<TrackOption>()
        p.currentTracks.groups.forEachIndexed { gi, g ->
            for (ti in 0 until g.length) {
                if (!g.isTrackSupported(ti)) continue
                val f = g.getTrackFormat(ti)
                val language = f.language?.takeIf { it != "und" }?.let { java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it } }
                val label = when (g.type) {
                    C.TRACK_TYPE_TEXT -> listOfNotNull(
                        f.label ?: language,
                        if (f.label != null && language != null && f.label != language) language else null,
                        if (f.selectionFlags and C.SELECTION_FLAG_FORCED != 0) "Forced" else null,
                    )
                    else -> listOfNotNull(
                        f.label ?: language,
                        audioCodecName(f.sampleMimeType, f.codecs),
                        channelLayout(f.channelCount),
                    )
                }.distinct().joinToString(" · ").ifBlank { "Track ${ti + 1}" }
                when (g.type) {
                    C.TRACK_TYPE_AUDIO -> audio += TrackOption(label, gi, ti, g.isTrackSelected(ti))
                    C.TRACK_TYPE_TEXT -> text += TrackOption(label, gi, ti, g.isTrackSelected(ti))
                    C.TRACK_TYPE_VIDEO -> {
                        val vLabel = listOfNotNull(
                            resolutionName(f.width, f.height),
                            if (f.bitrate > 0) "%.1f Mbps".format(f.bitrate / 1_000_000f) else null,
                            videoCodecName(f.sampleMimeType),
                            hdrName(f),
                        ).joinToString(" · ").ifBlank { "Video ${ti + 1}" }
                        video += TrackOption(vLabel, gi, ti, g.isTrackSelected(ti), f.height)
                    }
                }
            }
        }
        val vs = p.videoSize
        val info = if (vs.width > 0) {
            val fmt = p.videoFormat
            val fps = fmt?.frameRate?.takeIf { it > 0 } ?: _state.value.contentFps
            listOfNotNull(
                "${vs.width}×${vs.height}".let { r -> if (vs.width >= 3200) "4K · $r" else r },
                fps?.let { FrameRateEstimator.label(it) },
                videoCodecName(fmt?.sampleMimeType),
                hdrName(fmt),
                "Software".takeIf { isSoftwareDecoderName(_state.value.videoDecoder) },
            ).joinToString(" · ")
        } else null
        _state.update {
            it.copy(
                status = if (it.status == PlayStatus.ERROR && status != PlayStatus.PLAYING) it.status else status,
                error = if (status == PlayStatus.PLAYING) null else it.error,
                retrying = if (status == PlayStatus.PLAYING) false else it.retrying,
                videoSize = vs,
                videoInfo = info,
                audioTracks = audio,
                textTracks = text,
                videoTracks = video.sortedByDescending { v -> v.height },
                videoAuto = p.trackSelectionParameters.overrides.keys.none { k -> k.type == C.TRACK_TYPE_VIDEO },
            )
        }
    }

    private fun audioCodecName(mime: String?, codecs: String?): String? = when (mime) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3 -> "Dolby Digital+"
        MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos"
        MimeTypes.AUDIO_TRUEHD -> "TrueHD"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS"
        MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2 -> "MP2/MP3"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        null -> null
        else -> mime.substringAfter('/').uppercase()
    }

    private fun videoCodecName(mime: String?): String? = when (mime) {
        MimeTypes.VIDEO_H264 -> "H.264"
        MimeTypes.VIDEO_H265 -> "HEVC"
        MimeTypes.VIDEO_AV1 -> "AV1"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        null -> null
        else -> mime.substringAfter('/').uppercase()
    }

    private fun resolutionName(width: Int, height: Int): String? = when {
        width >= 3200 || height >= 2000 -> "4K"
        height > 0 -> "${height}p"
        else -> null
    }

    private fun hdrName(f: Format?): String? = when {
        f == null || f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> null // the codec name already says Dolby Vision
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
        else -> null
    }

    private fun channelLayout(n: Int): String? = when {
        n <= 0 -> null
        n == 1 -> "Mono"
        n == 2 -> "Stereo"
        n == 6 -> "5.1"
        n == 8 -> "7.1"
        else -> "${n}ch"
    }

    companion object {
        private const val TAG = "Player"
        private val RETRY_DELAYS = longArrayOf(1_000, 2_000, 5_000, 10_000)
        private val MEDIA_EXTENSIONS = setOf("ts", "mp4", "mkv", "avi", "mov", "m4v", "flv", "mpg", "mpeg", "webm", "mp3", "aac")
    }
}
