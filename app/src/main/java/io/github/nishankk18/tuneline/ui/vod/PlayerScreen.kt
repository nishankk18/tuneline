package io.github.nishankk18.tuneline.ui.vod

import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import io.github.nishankk18.tuneline.AppContainer
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.ProgressEntity
import io.github.nishankk18.tuneline.player.PlayKind
import io.github.nishankk18.tuneline.player.PlayStatus
import io.github.nishankk18.tuneline.ui.components.DialogOption
import io.github.nishankk18.tuneline.ui.components.OkPress
import io.github.nishankk18.tuneline.ui.components.Panel
import io.github.nishankk18.tuneline.ui.components.ProgressLine
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.components.formatDuration
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.playback.PlaybackDialog
import io.github.nishankk18.tuneline.ui.playback.PlaybackDialogs
import io.github.nishankk18.tuneline.ui.playback.formatDelay
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.PlaybackSession
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Fullscreen player for movies, episodes and catch-up.
 *
 * Controls hidden: ◀/▶ move along the timeline (a tap is 10 s; hold to go faster) and the video
 * jumps there when you let go; ⏪/⏩ 30 s, OK/▲/▼ show the control bar, MENU options.
 * Controls shown: the timeline (▲ from the buttons) works the same way; buttons for
 * −30/−10/play/+10/+30/next, audio, subtitles, quality and more.
 */
@Composable
fun PlayerScreen(initial: PlaybackSession, vm: TvViewModel, nav: Navigator) {
    val c = LocalContext.current.container
    val player = c.player
    val state by player.state.collectAsStateWithLifecycle()
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var session by remember { mutableStateOf(initial) }
    var osd by remember { mutableStateOf(true) }
    var controlsFocused by remember { mutableStateOf(false) }
    var activity by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<PlaybackDialog?>(null) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var seekFlash by remember { mutableStateOf<String?>(null) }
    var seekCount by remember { mutableIntStateOf(0) }
    // "Up next" card near the end of an episode; OK skips the credits.
    var upNextDismissed by remember(session) { mutableStateOf(false) }
    var nextPreview by remember(session) { mutableStateOf<PlaybackSession?>(null) }
    // Catch-up streams that can't seek natively are re-requested with an offset into the programme.
    var catchupOffsetSec by remember { mutableLongStateOf(0L) }
    // Scrubbing: ◀/▶ (and the ±10/30 buttons) move a marker along the timeline; the video jumps
    // there once the keys go quiet, instead of reloading on every step. Null = not scrubbing.
    var scrubTarget by remember { mutableStateOf<Long?>(null) }
    var scrubFrom by remember { mutableLongStateOf(0L) }
    var scrubKeys by remember { mutableIntStateOf(0) }
    var scrubHeld by remember { mutableStateOf(false) }
    var scrubPressAt by remember { mutableLongStateOf(0L) }
    var scrubLastAt by remember { mutableLongStateOf(0L) }
    // OK that jumped to the marker: its key-up mustn't also open the controls.
    var swallowOkUp by remember { mutableStateOf(false) }
    val timelineFocus = remember { FocusRequester() }
    var timelineFocused by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val controlsFocus = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    val ok = remember { OkPress() }
    val focusManager = LocalFocusManager.current
    // Episodes carry no credits markers, so the card shows for the last stretch of the episode.
    val creditsWindowMs = if (duration > 10 * 60_000) 90_000L else 30_000L
    val upNext = session.next != null && duration > 0 && (duration - position) in 1..creditsWindowMs &&
        dialog == null && !upNextDismissed && (state.status == PlayStatus.PLAYING || state.status == PlayStatus.PAUSED)
    LaunchedEffect(upNext) { if (upNext && nextPreview == null) nextPreview = session.next?.invoke() }

    fun poke() { activity++ }

    fun showControls() {
        osd = true
        poke()
        scope.launch {
            repeat(3) { withFrameNanos { } }
            runCatching { playFocus.requestFocus() }
        }
    }

    fun hideControls() {
        osd = false
        runCatching { rootFocus.requestFocus() }
    }

    LaunchedEffect(session) {
        catchupOffsetSec = 0
        scrubTarget = null
        player.play(session.request)
        osd = true
        poke()
    }
    // Auto-hide after a few seconds without input (not while paused or a dialog is open).
    LaunchedEffect(activity, dialog, state.status) {
        if (!osd) return@LaunchedEffect
        delay(5000)
        if (dialog == null && state.status == PlayStatus.PLAYING) hideControls()
    }
    // Keyed on a counter, not the text: two "+30s" in a row must restart the timer, or the label sticks.
    LaunchedEffect(seekCount) { if (seekFlash != null) { delay(900); seekFlash = null } }
    LaunchedEffect(dialog) {
        if (dialog != null) return@LaunchedEffect
        // Wait for the dialog to leave composition, then return to the button that opened it.
        repeat(2) { withFrameNanos { } }
        runCatching { if (osd) controlsFocus.requestFocus() else rootFocus.requestFocus() }
    }
    // Lift subtitles above the control bar while it is visible.
    LaunchedEffect(osd) { player.setSubtitleLift(if (osd) 0.30f else 0f) }
    DisposableEffect(Unit) { onDispose { player.setSubtitleLift(0f) } }

    // Position ticker + periodic progress save.
    LaunchedEffect(session) {
        var tick = 0
        while (true) {
            position = player.positionMs
            duration = player.durationMs
            if (++tick % 20 == 0) saveProgress(c, playlist?.id, session, position, duration)
            delay(500)
        }
    }

    // Finished: next episode or back.
    LaunchedEffect(state.status) {
        if (state.status == PlayStatus.ENDED && state.request?.id == session.request.id) {
            saveProgress(c, playlist?.id, session, duration, duration)
            val next = session.next?.invoke()
            if (next != null) session = next else nav.pop()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            saveProgress(c, playlist?.id, session, player.positionMs, player.durationMs)
            player.stop()
        }
    }

    BackHandler {
        when {
            scrubTarget != null -> {
                // Cancel: stay where the video is.
                scrubTarget = null
                scrubHeld = false
                poke()
            }
            dialog != null -> dialog = null
            upNext && !osd -> upNextDismissed = true
            osd -> hideControls() // first BACK only hides the controls; the next one leaves
            else -> nav.pop()
        }
    }

    fun seek(deltaMs: Long) {
        poke()
        seekFlash = (if (deltaMs > 0) "+" else "−") + "${kotlin.math.abs(deltaMs) / 1000}s"
        seekCount++
        val catchup = session.catchup
        if (session.request.kind == PlayKind.CATCHUP && player.durationMs <= 0 && catchup != null) {
            val total = catchup.programme.end - catchup.programme.start
            val currentSec = catchupOffsetSec + player.positionMs / 1000
            val target = (currentSec + deltaMs / 1000).coerceIn(0, (total - 30).coerceAtLeast(0))
            catchupOffsetSec = target
            vm.catchupSession(catchup.channel, catchup.programme, target)?.let { player.play(it.request) }
        } else {
            player.seekBy(deltaMs)
        }
    }

    /** Length and position as shown on the timeline (catch-up without native seeking counts its offset). */
    fun shownDuration(): Long =
        if (duration > 0) duration else session.catchup?.let { (it.programme.end - it.programme.start) * 1000 } ?: 0L

    fun shownPosition(): Long =
        if (session.request.kind == PlayKind.CATCHUP && duration <= 0) catchupOffsetSec * 1000 + position else position

    /** Go to [targetMs] on the timeline. */
    fun jumpTo(targetMs: Long) {
        val catchup = session.catchup
        if (session.request.kind == PlayKind.CATCHUP && player.durationMs <= 0 && catchup != null) {
            val total = catchup.programme.end - catchup.programme.start
            val sec = (targetMs / 1000).coerceIn(0, (total - 30).coerceAtLeast(0))
            catchupOffsetSec = sec
            vm.catchupSession(catchup.channel, catchup.programme, sec)?.let { player.play(it.request) }
        } else {
            player.seekTo(targetMs)
            position = targetMs // the bar shows the new spot straight away, not after the next tick
        }
    }

    fun commitScrub() {
        val target = scrubTarget ?: return
        scrubTarget = null
        scrubHeld = false
        poke()
        if (kotlin.math.abs(target - shownPosition()) >= 1_000) jumpTo(target)
    }

    /** Moves the marker by [step] ms; false when the length isn't known (then seek directly). */
    fun moveMarker(direction: Int, step: Long): Boolean {
        val dur = shownDuration()
        if (dur <= 0) return false
        val from = scrubTarget ?: shownPosition().also { scrubFrom = it }
        scrubTarget = Scrub.move(from, direction, step, dur)
        scrubKeys++
        osd = true
        poke()
        return true
    }

    /** A ◀/▶ (or ⏪/⏩ when [coarse]) key-down: a tap steps, holding speeds up. */
    fun scrubKey(direction: Int, e: KeyEvent, coarse: Boolean = false): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        val repeat = e.nativeKeyEvent.repeatCount
        if (repeat == 0) scrubPressAt = now
        val step = Scrub.step(repeat, now - scrubPressAt, now - scrubLastAt, shownDuration(), coarse)
        scrubLastAt = now
        scrubHeld = true
        if (moveMarker(direction, step)) return true
        scrubHeld = false
        return false
    }

    /** The ±10/30 buttons: taps add up on the marker and the video jumps once. */
    fun nudge(deltaMs: Long) {
        scrubHeld = false
        if (!moveMarker(if (deltaMs > 0) 1 else -1, kotlin.math.abs(deltaMs))) seek(deltaMs)
    }

    // Jump once the keys go quiet; if a key-up never arrives, jump anyway after 3 s.
    LaunchedEffect(scrubKeys, scrubHeld) {
        if (scrubTarget == null) return@LaunchedEffect
        delay(if (scrubHeld) 3_000 else 700)
        commitScrub()
    }

    /** [creditsSkipped]: leaving during the credits counts as having watched the episode. */
    fun playNext(creditsSkipped: Boolean = false) {
        val nextFn = session.next ?: return
        scope.launch {
            val dur = player.durationMs
            saveProgress(c, playlist?.id, session, if (creditsSkipped && dur > 0) dur else player.positionMs, dur)
            nextFn()?.let { session = it }
        }
    }


    /** The remote's media keys, wherever focus is (they reach here from the control bar too). */
    fun handleMediaKey(e: KeyEvent): Boolean {
        val down = e.type == KeyEventType.KeyDown
        val first = down && e.nativeKeyEvent.repeatCount == 0
        val paused = state.status == PlayStatus.PAUSED || state.status == PlayStatus.ENDED
        when (e.key) {
            Key.MediaPlayPause -> if (first) { player.togglePause(); osd = true; poke() }
            Key.MediaPlay -> if (first && paused) { player.togglePause(); osd = true; poke() }
            Key.MediaPause -> if (first && !paused) { player.togglePause(); osd = true; poke() }
            Key.MediaNext -> if (first) playNext()
            Key.MediaRewind, Key.MediaFastForward -> {
                val dir = if (e.key == Key.MediaFastForward) 1 else -1
                if (down) { if (!scrubKey(dir, e, coarse = true)) seek(dir * 30_000L) } else scrubHeld = false
            }
            else -> return false
        }
        return true
    }

    /** Keys while the control bar is hidden (root has focus). */
    fun handleRootKey(e: KeyEvent): Boolean {
        if (handleMediaKey(e)) return true
        if (!rootFocused) return false
        val repeat = e.nativeKeyEvent.repeatCount
        if (e.type == KeyEventType.KeyDown) {
            when (e.key) {
                Key.DirectionLeft, Key.DirectionRight -> {
                    osd = true
                    val dir = if (e.key == Key.DirectionRight) 1 else -1
                    if (!scrubKey(dir, e)) seek(dir * (if (repeat > 6) 60_000L else 10_000L))
                    return true
                }
                Key.DirectionUp, Key.DirectionDown -> { showControls(); return true }
                Key.Menu -> { dialog = PlaybackDialog.MAIN; return true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    if (scrubTarget != null) {
                        // OK while scrubbing: jump now.
                        if (repeat == 0) { commitScrub(); swallowOkUp = true }
                        return true
                    }
                    ok.onDown(repeat) { dialog = PlaybackDialog.MAIN }
                    return true
                }
            }
        } else if (e.type == KeyEventType.KeyUp) {
            when (e.key) {
                Key.DirectionLeft, Key.DirectionRight -> { scrubHeld = false; return true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    if (swallowOkUp) {
                        swallowOkUp = false
                        return true
                    }
                    ok.onUp {
                        when {
                            state.status == PlayStatus.ERROR -> player.retry()
                            upNext -> playNext(creditsSkipped = true)
                            else -> showControls()
                        }
                    }
                    return true
                }
            }
        }
        return false
    }

    /** Keys on the focused timeline: ◀ ▶ scrub, OK jumps (or pauses), ▼ back to the buttons. */
    fun handleTimelineKey(e: KeyEvent): Boolean {
        if (handleMediaKey(e)) return true
        val down = e.type == KeyEventType.KeyDown
        poke()
        when (e.key) {
            Key.DirectionLeft, Key.DirectionRight -> {
                val dir = if (e.key == Key.DirectionRight) 1 else -1
                if (down) { if (!scrubKey(dir, e)) seek(dir * 10_000L) } else scrubHeld = false
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (down && e.nativeKeyEvent.repeatCount == 0) { if (scrubTarget != null) commitScrub() else player.togglePause() }
            }
            Key.DirectionDown -> if (down) {
                commitScrub()
                runCatching { playFocus.requestFocus() }
            }
            Key.DirectionUp -> Unit
            else -> return false
        }
        return true
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .onFocusChanged { rootFocused = it.isFocused }
            .focusable()
            .onKeyEvent(::handleRootKey),
    ) {
        val shownPos = shownPosition()
        val shownDur = shownDuration()

        when (state.status) {
            PlayStatus.LOADING, PlayStatus.BUFFERING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
            PlayStatus.ERROR -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Panel(Modifier.widthIn(max = 560.dp)) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Playback failed", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(state.error ?: "", color = Palette.TextDim)
                        Spacer(Modifier.height(8.dp))
                        Text(if (state.retrying) "Retrying… · BACK to leave" else "OK to retry · BACK to leave", color = Palette.TextFaint, fontSize = 13.sp)
                    }
                }
            }
            else -> Unit
        }

        if (upNext) {
            UpNextCard(
                nextPreview?.request?.subtitle,
                remainingSec = ((duration - position) / 1000).coerceAtLeast(0),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = Safe.H, bottom = if (osd) 170.dp else 48.dp),
            )
        }

        seekFlash?.let {
            Panel(Modifier.align(Alignment.Center)) {
                Text(it, fontSize = 34.sp, modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
            }
        }

        AnimatedVisibility(osd, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                // Top: title
                Box(Modifier.fillMaxWidth().height(170.dp).background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))))
                Column(Modifier.padding(horizontal = Safe.H, vertical = Safe.V)) {
                    Text(session.request.title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    session.request.subtitle?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = Palette.TextDim, maxLines = 1) }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.videoInfo?.let { Text(it, fontSize = 12.sp, color = Palette.TextFaint) }
                        if (state.subtitleDelayMs != 0L) Text("Subtitles ${formatDelay(state.subtitleDelayMs)}", fontSize = 12.sp, color = Palette.Accent)
                        if (state.speed != 1f) Text("${state.speed}×", fontSize = 12.sp, color = Palette.Accent)
                    }
                }
                // Bottom: progress + controls
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000), Color(0xF2000000))))
                        .padding(start = Safe.H, end = Safe.H, bottom = Safe.V, top = 56.dp),
                ) {
                    // The timeline: ▲ from the buttons focuses it.
                    val target = scrubTarget
                    val at = target ?: shownPos
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(timelineFocus)
                            .onFocusChanged { timelineFocused = it.isFocused }
                            .focusable()
                            .onPreviewKeyEvent(::handleTimelineKey),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            formatDuration(at),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (target != null) FontWeight.Bold else null,
                        )
                        Spacer(Modifier.width(14.dp))
                        Timeline(shownPos, shownDur, target, scrubFrom, timelineFocused, Modifier.weight(1f))
                        Spacer(Modifier.width(14.dp))
                        Text(
                            if (shownDur > 0) "−" + formatDuration((shownDur - at).coerceAtLeast(0)) else "--:--",
                            style = MaterialTheme.typography.titleSmall,
                            color = Palette.TextDim,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(controlsFocus)
                            .focusRestorer(playFocus)
                            .focusGroup()
                            .onFocusChanged { controlsFocused = it.hasFocus }
                            .onPreviewKeyEvent {
                                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                poke()
                                // Compose's default search can't jump the gap between the seek buttons
                                // and the track buttons; step through the row explicitly.
                                when (it.key) {
                                    Key.DirectionRight, Key.DirectionLeft -> {
                                        val forward = it.key == Key.DirectionRight
                                        val moved = focusManager.moveFocus(if (forward) FocusDirection.Next else FocusDirection.Previous)
                                        // Don't wander off either end of the bar (onto the timeline or away).
                                        if (moved && !controlsFocused) focusManager.moveFocus(if (forward) FocusDirection.Previous else FocusDirection.Next)
                                        true
                                    }
                                    Key.DirectionUp -> runCatching { timelineFocus.requestFocus() }.isSuccess
                                    else -> false
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ControlButton(Icons.Default.Replay30, "Back 30 seconds") { nudge(-30_000) }
                        ControlButton(Icons.Default.Replay10, "Back 10 seconds") { nudge(-10_000) }
                        ControlButton(
                            if (state.status == PlayStatus.PAUSED || state.status == PlayStatus.ENDED) Icons.Default.PlayArrow else Icons.Default.Pause,
                            "Play / pause",
                            big = true,
                            modifier = Modifier.focusRequester(playFocus),
                        ) { player.togglePause() }
                        ControlButton(Icons.Default.Forward10, "Forward 10 seconds") { nudge(10_000) }
                        ControlButton(Icons.Default.Forward30, "Forward 30 seconds") { nudge(30_000) }
                        if (session.next != null) ControlButton(Icons.Default.SkipNext, "Next episode") { playNext() }
                        Spacer(Modifier.weight(1f))
                        ControlButton(Icons.Default.Audiotrack, "Audio") { dialog = PlaybackDialog.AUDIO }
                        ControlButton(Icons.Default.Subtitles, "Subtitles") { dialog = PlaybackDialog.SUBTITLES }
                        ControlButton(Icons.Default.ClosedCaption, "Subtitle sync") { dialog = PlaybackDialog.SUB_SYNC }
                        ControlButton(Icons.Default.HighQuality, "Video quality") { dialog = PlaybackDialog.QUALITY }
                        ControlButton(Icons.Default.MoreHoriz, "More options") { dialog = PlaybackDialog.MAIN }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        when {
                            scrubTarget != null -> "Let go to jump there · OK jumps now · BACK cancels"
                            timelineFocused -> "◀ ▶ move along the timeline (hold to go faster) · OK pause · ▼ buttons"
                            controlsFocused -> "▲ timeline · BACK hides the controls"
                            else -> "◀ ▶ move along the timeline (hold to go faster) · OK for controls · hold OK for options"
                        },
                        fontSize = 12.sp,
                        color = Palette.TextFaint,
                    )
                }
            }
        }

        PlaybackDialogs(
            which = dialog,
            controller = player,
            onChange = { dialog = it },
            title = session.request.title,
            extra = buildList {
                if (session.next != null) add(DialogOption("Next episode", icon = Icons.Default.SkipNext) { dialog = null; playNext() })
            },
        )
    }

    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
}

/**
 * The progress bar. Focused or scrubbing, it thickens and shows a handle; while scrubbing, the
 * handle sits at the target with its time and the size of the jump ("+12:30") above it.
 */
@Composable
private fun Timeline(position: Long, duration: Long, target: Long?, from: Long, focused: Boolean, modifier: Modifier = Modifier) {
    fun frac(ms: Long) = if (duration > 0) (ms.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val active = focused || target != null
    val bar = if (active) 8.dp else 5.dp
    BoxWithConstraints(modifier.height(28.dp), contentAlignment = Alignment.CenterStart) {
        val w = maxWidth
        Box(Modifier.fillMaxWidth().height(bar).clip(RoundedCornerShape(bar / 2)).background(Color(0x40FFFFFF)))
        Box(Modifier.width(w * frac(position)).height(bar).clip(RoundedCornerShape(bar / 2)).background(Palette.Primary))
        if (target != null) {
            val a = minOf(frac(position), frac(target))
            val b = maxOf(frac(position), frac(target))
            Box(Modifier.offset(x = w * a).width(w * (b - a)).height(bar).background(Color(0x99FFFFFF)))
        }
        if (active) {
            Box(Modifier.offset(x = w * frac(target ?: position) - 10.dp).size(20.dp).clip(CircleShape).background(Color.White))
        }
        if (target != null) {
            Column(
                Modifier
                    // Centred over the handle, kept within the bar, drawn above it.
                    .layout { measurable, constraints ->
                        val p = measurable.measure(Constraints())
                        val x = ((w * frac(target)).roundToPx() - p.width / 2).coerceIn(0, (constraints.maxWidth - p.width).coerceAtLeast(0))
                        layout(0, 0) { p.place(x, -p.height - 16.dp.roundToPx()) }
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xE6000000))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(formatDuration(target), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(Scrub.delta(target - from), fontSize = 13.sp, color = Palette.TextDim)
            }
        }
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    big: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 4.dp)) {
        TvSurface(
            onClick = onClick,
            shape = CircleShape,
            container = Color(0x33FFFFFF),
            focusedContainer = Palette.Primary,
            focusedScale = 1.1f,
            modifier = modifier.size(if (big) 64.dp else 52.dp).onFocusChanged { focused = it.isFocused },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, label, Modifier.size(if (big) 34.dp else 26.dp))
            }
        }
        Text(
            if (focused) label else " ",
            fontSize = 11.sp,
            color = Palette.TextDim,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun saveProgress(c: AppContainer, playlistId: Long?, session: PlaybackSession, pos: Long, dur: Long) {
    val target = session.progress ?: return
    if (playlistId == null || pos <= 0) return
    c.appScope.launch {
        c.vod.saveProgress(ProgressEntity(playlistId, target.type, target.itemKey, target.title, target.poster, pos, dur))
    }
}

/** Bottom-right "Up next" card shown during the credits. */
@Composable
private fun UpNextCard(nextTitle: String?, remainingSec: Long, modifier: Modifier = Modifier) {
    Panel(modifier.widthIn(max = 420.dp)) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text("Up next", style = MaterialTheme.typography.labelMedium, color = Palette.Accent)
            nextTitle?.let { Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.Primary).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("OK", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.OnPrimary)
                }
                Spacer(Modifier.width(10.dp))
                Text("Skip credits · plays by itself in ${remainingSec}s", color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
