package io.github.nishankk18.tuneline.ui.multiview

import io.github.nishankk18.tuneline.ui.shell.Route
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.snapshotFlow
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.repo.StatsTag
import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.BehindLiveWindowException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.AppContainer
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.player.Quality
import io.github.nishankk18.tuneline.player.IptvRenderersFactory
import io.github.nishankk18.tuneline.provider.m3u.FreeTv
import io.github.nishankk18.tuneline.player.StreamSources
import io.github.nishankk18.tuneline.player.SubtitleDelay
import io.github.nishankk18.tuneline.ui.components.OkPress
import io.github.nishankk18.tuneline.ui.components.Panel
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.live.ChannelListOverlay
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Section
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class TileStatus { EMPTY, LOADING, PLAYING, PAUSED, WAITING, ERROR }

/** One screen of multi-view. Snapshot state, so the UI follows it directly. */
class MultiTile(val index: Int) {
    var channel by mutableStateOf<ChannelEntity?>(null)
    var player by mutableStateOf<ExoPlayer?>(null)
    var status by mutableStateOf(TileStatus.EMPTY)
    var message by mutableStateOf<String?>(null)
    internal var job: Job? = null
    internal var retries = 0
    internal var forceHls = false
}

/**
 * Runs up to four live channels at once, one ExoPlayer each. Only the selected screen has its
 * audio track enabled (disabled, not just muted, so passthrough to a soundbar stays single).
 * Never starts more streams than the account allows.
 */
@OptIn(UnstableApi::class)
class MultiViewController(private val c: AppContainer, private val context: Context, private val scope: CoroutineScope) {
    val tiles = List(4) { MultiTile(it) }
    var layout by mutableIntStateOf(4)
    var selected by mutableIntStateOf(0)
    var muted by mutableStateOf(false)
    /** Streams the account may run at once; null when the provider doesn't say. */
    var maxStreams by mutableStateOf<Int?>(null)
    private var playlist: PlaylistEntity? = null
    /** False while the app is in the background: nothing may start then. */
    private var foreground = true

    val visible: List<MultiTile> get() = tiles.take(layout)

    /** Loads the saved screens (plus [withChannel] on the first one) and the account's limit, then starts playback. */
    suspend fun open(p: PlaylistEntity, savedLayout: Int, saved: List<String>, withChannel: String?, lookup: (String) -> ChannelEntity?) {
        playlist = p
        layout = if (savedLayout == 2) 2 else 4
        tiles.forEachIndexed { i, t -> t.channel = saved.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let(lookup) }
        withChannel?.let(lookup)?.let { ch ->
            val at = tiles.indexOfFirst { it.channel?.key == ch.key }
            if (at >= 0 && at < layout) selected = at else { tiles[0].channel = ch; selected = 0 }
        }
        tiles.forEach { if (it.channel == null) it.status = TileStatus.EMPTY }
        if (p.type == PlaylistType.XTREAM) {
            maxStreams = withTimeoutOrNull(6_000) { runCatching { c.providers.get(p).login().maxConnections }.getOrNull() }?.takeIf { it > 0 }
        }
        persist()
        // Home may have been pressed while waiting for the login; resumeAll() starts them then.
        if (foreground) startVisible()
    }

    fun assign(i: Int, ch: ChannelEntity) {
        val t = tiles[i]
        t.channel = ch
        selected = i
        start(t, preferThis = true)
        persist()
    }

    fun clear(i: Int) {
        val t = tiles[i]
        stop(t)
        t.channel = null
        t.status = TileStatus.EMPTY
        t.message = null
        persist()
        startWaiting()
    }

    fun changeLayout(n: Int) {
        if (n == layout) return
        layout = n
        tiles.drop(n).forEach { stop(it); if (it.channel != null) it.status = TileStatus.WAITING }
        if (selected >= n) selected = 0
        persist()
        startVisible()
        // The selection may have moved to screen 1, which might not have had the sound.
        applyAudio()
    }

    fun select(i: Int) {
        if (selected == i) return
        selected = i
        applyAudio()
    }

    fun toggleMute() {
        muted = !muted
        applyAudio()
    }

    fun togglePause(i: Int) {
        val t = tiles[i]
        val p = t.player ?: return
        if (p.isPlaying) {
            p.pause()
            t.status = TileStatus.PAUSED
        } else {
            p.seekToDefaultPosition()
            p.play()
        }
    }

    /** A waiting screen was chosen: on a limited plan, move a stream here from another screen. */
    fun playHere(i: Int) {
        val t = tiles[i]
        if (t.channel == null) return
        val limit = maxStreams
        if (limit != null && activeStreams() >= limit) {
            visible.filter { it.index != i && it.player != null }.take(activeStreams() - limit + 1).forEach {
                stop(it)
                it.status = TileStatus.WAITING
                it.message = limitMessage(limit)
            }
        }
        selected = i
        start(t, preferThis = true)
    }

    /** App went to the background: free every decoder and connection, keep the channels. */
    fun suspendAll() {
        foreground = false
        tiles.forEach { stop(it) }
    }

    fun resumeAll() {
        foreground = true
        startVisible()
    }

    fun releaseAll() = tiles.forEach { stop(it) }

    private fun startVisible() {
        // The selected screen first, so on a limited plan it's the one that plays.
        (listOf(tiles[selected]) + visible.filter { it.index != selected })
            .filter { it.channel != null && it.player == null }
            .forEach { start(it, preferThis = false) }
    }

    private fun startWaiting() = visible.filter { it.status == TileStatus.WAITING }.forEach { start(it, preferThis = false) }

    private fun activeStreams() = visible.count { it.player != null }

    private fun limitMessage(limit: Int) =
        "Your plan allows $limit stream${if (limit == 1) "" else "s"} at a time. Press OK to watch this screen instead."

    private fun start(t: MultiTile, preferThis: Boolean) {
        stop(t)
        val ch = t.channel ?: return
        val p = playlist ?: return
        val limit = maxStreams
        if (limit != null && activeStreams() >= limit) {
            if (preferThis) return playHere(t.index)
            t.status = TileStatus.WAITING
            t.message = limitMessage(limit)
            return
        }
        t.status = TileStatus.LOADING
        t.message = null
        t.retries = 0
        t.forceHls = false
        val player = newPlayer(t)
        t.player = player
        applyAudio()
        t.job = scope.launch { load(t, player, ch, p) }
    }

    private suspend fun load(t: MultiTile, player: ExoPlayer, ch: ChannelEntity, p: PlaylistEntity) {
        val stream = try {
            c.providers.get(p).resolveLive(ch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A replaced or restarted load must not fail the screen's new one.
            if (!currentCoroutineContext().isActive || t.player !== player) return
            fail(t, "Couldn't open this channel")
            return
        }
        if (t.player !== player) return
        val format = if (t.forceHls) "hls" else StreamSources.guessFormat(stream)
        player.setMediaSource(StreamSources.build(context, c.http, stream, format))
        player.prepare()
        player.playWhenReady = true
    }

    private fun restart(t: MultiTile) {
        val player = t.player ?: return
        val ch = t.channel ?: return
        val p = playlist ?: return
        t.job?.cancel()
        player.stop()
        t.status = TileStatus.LOADING
        t.job = scope.launch { load(t, player, ch, p) }
    }

    private fun stop(t: MultiTile) {
        t.job?.cancel()
        t.job = null
        t.player?.release()
        t.player = null
    }

    private fun fail(t: MultiTile, message: String) {
        stop(t)
        t.status = TileStatus.ERROR
        t.message = message
        startWaiting()
    }

    private fun applyAudio() {
        tiles.forEach { t ->
            val p = t.player ?: return@forEach
            val on = t.index == selected && !muted
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !on).build()
        }
    }

    private fun newPlayer(t: MultiTile): ExoPlayer {
        val renderers = IptvRenderersFactory(context, SubtitleDelay())
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val p = ExoPlayer.Builder(context, renderers)
            .setTrackSelector(Quality.trackSelector(context))
            .setBandwidthMeter(Quality.bandwidthMeter(context))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 30_000, 1_000, 2_000).build())
            // Audio focus is managed here (one audible screen), not by each player.
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build()
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            // A screen is at most half of a 4K picture, so 1080p is already pixel-sharp there.
            .setMaxVideoSize(1920, 1080)
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) = update(t, p)
            override fun onIsPlayingChanged(isPlaying: Boolean) = update(t, p)
            override fun onPlayerError(error: PlaybackException) = onError(t, p, error)
        })
        return p
    }

    private fun update(t: MultiTile, p: ExoPlayer) {
        if (t.player !== p) return
        // A live stream "ends" when the server closes the connection: reconnect, don't freeze.
        if (p.playbackState == Player.STATE_ENDED) return retryOrFail(t, p)
        t.status = when {
            p.isPlaying -> TileStatus.PLAYING.also { t.retries = 0 }
            p.playbackState == Player.STATE_READY && !p.playWhenReady -> TileStatus.PAUSED
            p.playbackState == Player.STATE_BUFFERING -> TileStatus.LOADING
            else -> t.status
        }
    }

    private fun onError(t: MultiTile, p: ExoPlayer, error: PlaybackException) {
        if (t.player !== p) return
        Log.w("MultiView", "screen ${t.index + 1}: ${error.errorCodeName}")
        val http = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        val parsing = error.errorCode in 3001..3004 || generateSequence<Throwable>(error) { it.cause }.any { it is UnrecognizedInputFormatException }
        when {
            error.cause is BehindLiveWindowException || error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                p.seekToDefaultPosition()
                p.prepare()
            }
            http != null && http.responseCode in listOf(401, 403, 429, 458, 509) ->
                fail(t, "Your provider refused this stream. Your plan may not allow this many at once.")
            parsing && !t.forceHls -> {
                t.forceHls = true
                restart(t)
            }
            error.errorCode in 4000..4999 -> fail(t, "No free video decoder for another screen")
            else -> retryOrFail(t, p)
        }
    }

    private fun retryOrFail(t: MultiTile, p: ExoPlayer) {
        if (t.retries >= 3) return fail(t, "This channel isn't playing right now. Press OK for options.")
        t.retries++
        t.status = TileStatus.LOADING
        scope.launch {
            delay(2_000L * t.retries)
            if (t.player === p) restart(t)
        }
    }

    private fun persist() {
        val p = playlist ?: return
        val keys = tiles.map { it.channel?.key.orEmpty() }
        scope.launch { c.settings.setMultiView(p.id, layout, keys) }
    }
}

/** Two or four live channels at once; the selected screen has the sound. */
@OptIn(UnstableApi::class)
@Composable
fun MultiViewScreen(vm: TvViewModel, nav: Navigator, withChannel: String?) {
    val c = LocalContext.current.container
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val mv = remember { MultiViewController(c, appContext, scope) }
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    var toolbarFor by remember { mutableStateOf<Int?>(null) }
    var pickerFor by remember { mutableStateOf<Int?>(null) }
    val tileFocus = remember { List(4) { FocusRequester() } }
    val toolbarFocus = remember { FocusRequester() }

    fun focusTile(i: Int) = scope.launch {
        repeat(2) { withFrameNanos { } }
        runCatching { tileFocus[i].requestFocus() }
    }

    LaunchedEffect(playlist?.id) {
        val p = playlist ?: return@LaunchedEffect
        val (savedLayout, savedKeys) = c.settings.multiView(p.id)
        // Nothing saved for this playlist yet: start with the channel you were watching.
        val anySaved = savedKeys.any { it.isNotEmpty() && vm.channelByKey(it) != null }
        val first = withChannel ?: vm.current.value?.key?.takeIf { !anySaved }
        mv.open(p, savedLayout, savedKeys, first) { key -> vm.channelByKey(key) }
        focusTile(mv.selected)
    }
    DisposableEffect(Unit) { onDispose { mv.releaseAll(); c.stats.set("multiview", null) } }
    // Keep the TV awake while screens play, or the screensaver stops them. A view of its own, so it
    // never fights the main player's keep-awake flag on the shared Compose view.
    val awake = mv.visible.any { it.player != null && (it.status == TileStatus.PLAYING || it.status == TileStatus.LOADING) }
    AndroidView(factory = { android.view.View(it) }, update = { it.keepScreenOn = awake }, modifier = Modifier.size(0.dp))
    // Watch stats: the selected screen counts while it's playing.
    LaunchedEffect(mv) {
        snapshotFlow {
            val t = mv.tiles[mv.selected]
            t.channel?.takeIf { t.player != null && t.status == TileStatus.PLAYING }
        }.collect { ch -> c.stats.set("multiview", ch?.let { StatsTag(it.playlistId, ContentType.LIVE, it.key, it.name) }) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> mv.suspendAll()
                Lifecycle.Event.ON_START -> if (mv.tiles.any { it.channel != null }) mv.resumeAll()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    fun exit(fullscreen: Int? = null) {
        val ch = mv.tiles[fullscreen ?: mv.selected].channel
        // Free every connection before the main player asks for one.
        mv.releaseAll()
        if (ch != null) vm.tune(ch)
        // Full screen opens on top, so BACK returns to the screens; leaving multi-view goes to Live TV.
        if (fullscreen != null) nav.push(Route.Live) else nav.openSection(Section.TV)
    }

    BackHandler {
        when {
            pickerFor != null -> pickerFor = null
            toolbarFor != null -> {
                val i = toolbarFor!!
                toolbarFor = null
                focusTile(i)
            }
            else -> exit()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        @Composable
        fun tile(i: Int, modifier: Modifier) = TileView(
            tile = mv.tiles[i],
            selected = mv.selected == i,
            muted = mv.muted,
            layout = mv.layout,
            toolbarOpen = toolbarFor == i,
            focus = tileFocus[i],
            toolbarFocus = toolbarFocus,
            modifier = modifier,
            onFocused = { mv.select(i) },
            onOk = {
                val t = mv.tiles[i]
                when {
                    t.channel == null -> pickerFor = i
                    t.status == TileStatus.WAITING -> mv.playHere(i)
                    else -> {
                        toolbarFor = i
                        scope.launch {
                            withFrameNanos { }
                            runCatching { toolbarFocus.requestFocus() }
                        }
                    }
                }
            },
            onChangeChannel = { toolbarFor = null; pickerFor = i },
            onLayout = { toolbarFor = null; mv.changeLayout(if (mv.layout == 4) 2 else 4); focusTile(mv.selected) },
            onPause = { if (mv.tiles[i].status == TileStatus.ERROR) { toolbarFor = null; mv.playHere(i); focusTile(i) } else mv.togglePause(i) },
            onMute = { mv.toggleMute() },
            onFullscreen = { exit(fullscreen = i) },
            onClose = { toolbarFor = null; mv.clear(i); focusTile(i) },
        )

        if (mv.layout == 2) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                tile(0, Modifier.weight(1f).aspectRatio(16f / 9f))
                tile(1, Modifier.weight(1f).aspectRatio(16f / 9f))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(1f)) {
                    tile(0, Modifier.weight(1f).fillMaxHeight())
                    tile(1, Modifier.weight(1f).fillMaxHeight())
                }
                Row(Modifier.weight(1f)) {
                    tile(2, Modifier.weight(1f).fillMaxHeight())
                    tile(3, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        val limit = mv.maxStreams
        if (limit == 1 && mv.tiles.take(mv.layout).count { it.channel != null } > 1) {
            val playlists by vm.playlists.collectAsStateWithLifecycle()
            val freeTv = playlists.any { FreeTv.isFreeTv(it) }
            Panel(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)) {
                Text(
                    "Your plan allows 1 stream at a time, so one screen plays. Press OK on another screen to switch to it." +
                        if (freeTv) " To watch several at once, switch to Free TV at the top of the menu." else
                            " For several at once, add Free TV in Settings → Playlists.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp).widthIn(max = 720.dp),
                )
            }
        }

        pickerFor?.let { i ->
            // Open on the group of the channel already on this screen (else the one you were watching).
            val groups by vm.groups.collectAsStateWithLifecycle()
            val currentGroup by vm.currentGroupId.collectAsStateWithLifecycle()
            val tileGroup = mv.tiles[i].channel?.categoryId?.takeIf { cat -> groups.any { it.id == cat } }
            ChannelListOverlay(
                vm = vm,
                currentKey = mv.tiles[i].channel?.key,
                initialGroup = tileGroup ?: currentGroup,
                onTune = { ch, _ ->
                    pickerFor = null
                    if (vm.isLocked(ch)) vm.requestUnlock { mv.assign(i, ch) } else mv.assign(i, ch)
                    focusTile(i)
                },
                onChannelMenu = {},
                onOpenSideMenu = {},
                onDismiss = { pickerFor = null; focusTile(i) },
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TileView(
    tile: MultiTile,
    selected: Boolean,
    muted: Boolean,
    layout: Int,
    toolbarOpen: Boolean,
    focus: FocusRequester,
    toolbarFocus: FocusRequester,
    modifier: Modifier,
    onFocused: () -> Unit,
    onOk: () -> Unit,
    onChangeChannel: () -> Unit,
    onLayout: () -> Unit,
    onPause: () -> Unit,
    onMute: () -> Unit,
    onFullscreen: () -> Unit,
    onClose: () -> Unit,
) {
    val ok = remember { OkPress() }
    Box(
        modifier
            .padding(3.dp)
            .border(if (selected) 3.dp else 1.dp, if (selected) Palette.Primary else Color(0x33FFFFFF), RoundedCornerShape(6.dp))
            .padding(3.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black)
            .focusRequester(focus)
            .onFocusChanged { if (it.hasFocus) onFocused() }
            .focusable()
            .onKeyEvent { e ->
                val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isOk) return@onKeyEvent false
                if (e.type == KeyEventType.KeyDown) ok.onDown(e.nativeKeyEvent.repeatCount) { onOk() } else ok.onUp { onOk() }
                true
            },
    ) {
        tile.player?.let { p ->
            ContentFrame(player = p, modifier = Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_SURFACE_VIEW, contentScale = ContentScale.Fit)
        }
        when (tile.status) {
            TileStatus.EMPTY -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Add, null, Modifier.size(if (layout == 4) 44.dp else 56.dp), tint = if (selected) Palette.Text else Palette.TextFaint)
                Spacer(Modifier.height(6.dp))
                Text(if (selected) "Press OK to add a channel" else "Add a channel", color = if (selected) Palette.Text else Palette.TextFaint)
            }
            TileStatus.LOADING -> Spinner(Modifier.align(Alignment.Center))
            TileStatus.PAUSED -> Icon(Icons.Default.Pause, null, Modifier.align(Alignment.Center).size(48.dp), tint = Color.White)
            TileStatus.WAITING, TileStatus.ERROR -> Panel(Modifier.align(Alignment.Center).padding(16.dp)) {
                Text(
                    tile.message.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).widthIn(max = 380.dp),
                )
            }
            TileStatus.PLAYING -> Unit
        }
        tile.channel?.let { ch ->
            Row(
                Modifier.align(Alignment.BottomStart).padding(10.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Palette.Overlay.copy(alpha = 0.75f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${ch.number}", color = Palette.Primary, fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                Text(ch.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 320.dp))
            }
        }
        if (selected && tile.player != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape).background(Palette.Overlay.copy(alpha = 0.75f)).padding(6.dp)) {
                Icon(if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, if (muted) "Muted" else "Sound from this screen", Modifier.size(20.dp), tint = if (muted) Palette.TextDim else Palette.Primary)
            }
        }
        if (toolbarOpen) {
            Row(
                Modifier.align(Alignment.TopStart).padding(14.dp).focusProperties { onExit = { cancelFocusChange() } }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RoundButton(if (tile.channel == null) Icons.Default.Add else Icons.Default.SwapHoriz, "Change channel", Modifier.focusRequester(toolbarFocus), onClick = onChangeChannel)
                RoundButton(if (layout == 4) Icons.Default.ViewColumn else Icons.Default.GridView, if (layout == 4) "2 screens" else "4 screens", onClick = onLayout)
                // One button whose icon changes: swapping in a different button would drop focus,
                // and focus (with the sound) would jump to another screen.
                RoundButton(
                    when (tile.status) {
                        TileStatus.ERROR -> Icons.Default.Refresh
                        TileStatus.PAUSED -> Icons.Default.PlayArrow
                        else -> Icons.Default.Pause
                    },
                    when (tile.status) {
                        TileStatus.ERROR -> "Retry"
                        TileStatus.PAUSED -> "Play"
                        else -> "Pause"
                    },
                    onClick = onPause,
                )
                RoundButton(if (muted) Icons.Default.VolumeUp else Icons.Default.VolumeOff, if (muted) "Unmute" else "Mute", onClick = onMute)
                RoundButton(Icons.Default.Fullscreen, "Full screen", onClick = onFullscreen)
                RoundButton(Icons.Default.Close, "Close", danger = true, onClick = onClose)
            }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TvSurface(
            onClick = onClick,
            shape = CircleShape,
            container = if (danger) Color(0xCCB3261E) else Color(0x99000000),
            focusedContainer = if (danger) Color(0xFFE5484D) else Palette.Primary,
            focusedScale = 1.1f,
            modifier = modifier.size(48.dp).onFocusChanged { focused = it.isFocused },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(24.dp)) }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.clip(RoundedCornerShape(4.dp)).background(if (focused) Color(0xB3000000) else Color.Transparent).padding(horizontal = 6.dp, vertical = 1.dp)) {
            Text(if (focused) label else " ", fontSize = 12.sp, color = Color.White, maxLines = 1)
        }
    }
}
