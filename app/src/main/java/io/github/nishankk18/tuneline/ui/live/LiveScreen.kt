package io.github.nishankk18.tuneline.ui.live

import androidx.compose.runtime.withFrameNanos
import io.github.nishankk18.tuneline.ui.components.OverlayDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.sync.SyncStatus
import io.github.nishankk18.tuneline.player.PlayKind
import io.github.nishankk18.tuneline.player.PlayStatus
import io.github.nishankk18.tuneline.player.PlayerController
import io.github.nishankk18.tuneline.ui.components.ChannelLogo
import io.github.nishankk18.tuneline.ui.components.DialogOption
import io.github.nishankk18.tuneline.ui.components.EmptyState
import io.github.nishankk18.tuneline.ui.components.OptionsDialog
import io.github.nishankk18.tuneline.ui.components.Panel
import io.github.nishankk18.tuneline.ui.components.Pill
import io.github.nishankk18.tuneline.ui.components.ProgressLine
import io.github.nishankk18.tuneline.ui.components.Toast
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.components.epoch
import io.github.nishankk18.tuneline.ui.components.nowSec
import io.github.nishankk18.tuneline.ui.components.rememberTimeFormatter
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Route
import io.github.nishankk18.tuneline.ui.shell.Section
import io.github.nishankk18.tuneline.ui.shell.SideMenu
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.shell.rememberRefreshState
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.delay

private enum class Overlay { NONE, CHANNELS, MINI_GUIDE, MENU, CONTEXT, PLAYBACK, EXIT }

/**
 * "Exit Tuneline?": BACK again or Exit leaves; Keep watching (focused) stays, as does doing
 * nothing for a few seconds.
 */
@Composable
private fun ExitDialog(onStay: () -> Unit, onExit: () -> Unit) {
    val focus = remember { FocusRequester() }
    OverlayDialog(onDismiss = onExit, width = 560.dp) {
        Column {
            Text("Exit Tuneline?", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text("Press BACK again to exit.", style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Keep watching", onStay, Modifier.focusRequester(focus), primary = true)
                TvButton("Exit", onExit)
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    LaunchedEffect(Unit) {
        delay(8_000)
        onStay()
    }
}

@Composable
fun LiveScreen(vm: TvViewModel, player: PlayerController, nav: Navigator, onExit: () -> Unit) {
    val channel by vm.current.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    val pstate by player.state.collectAsStateWithLifecycle()
    val sync by vm.syncStatus.collectAsStateWithLifecycle()
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val channels by vm.allChannels.collectAsStateWithLifecycle()
    val favorites by vm.favoriteKeys.collectAsStateWithLifecycle()
    val tuneEvents by vm.tuneEvents.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currentGroup by vm.currentGroupId.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()

    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var menuChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var playbackDialog by remember { mutableStateOf<io.github.nishankk18.tuneline.ui.playback.PlaybackDialog?>(null) }
    var infoVisible by remember { mutableStateOf(false) }
    var infoExtended by remember { mutableStateOf(false) }
    var number by remember { mutableStateOf("") }
    var toast by remember { mutableStateOf<String?>(null) }
    // Counted per message so the hide timer restarts even when the same text is shown again.
    var toastCount by remember { mutableIntStateOf(0) }
    fun showToast(text: String) {
        toast = text
        toastCount++
    }
    val ok = remember { io.github.nishankk18.tuneline.ui.components.OkPress() }
    val rootFocus = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    // Say something when a channel is slow to start instead of spinning silently.
    val waiting = pstate.status == PlayStatus.LOADING || pstate.status == PlayStatus.BUFFERING
    var slowStart by remember { mutableStateOf(false) }
    LaunchedEffect(pstate.request?.id, waiting) {
        slowStart = false
        if (waiting) {
            kotlinx.coroutines.delay(8_000)
            slowStart = true
        }
    }

    LaunchedEffect(Unit) { vm.ensureLivePlaying() }
    LaunchedEffect(playlist?.id) { overlay = Overlay.NONE }
    LaunchedEffect(tuneEvents) {
        if (tuneEvents == 0) return@LaunchedEffect
        infoVisible = true
        delay(4500)
        if (!infoExtended) infoVisible = false
    }
    LaunchedEffect(number) {
        if (number.isEmpty()) return@LaunchedEffect
        delay(1500)
        if (!vm.tuneNumber(number.toInt())) showToast("No channel $number")
        number = ""
    }
    LaunchedEffect(toastCount) { if (toast != null) { delay(2500); toast = null } }
    LaunchedEffect(overlay) { if (overlay == Overlay.NONE) runCatching { rootFocus.requestFocus() } }

    BackHandler {
        when {
            number.isNotEmpty() -> number = ""
            // Watching a channel opened from Search, the guide or multi-view: back to it.
            nav.stack.size > 1 -> nav.pop()
            infoVisible -> { infoVisible = false; infoExtended = false }
            // Leaving takes a second BACK, so one pressed by mistake only asks.
            else -> overlay = Overlay.EXIT
        }
    }

    fun openContext(ch: ChannelEntity?) {
        menuChannel = ch ?: channel
        overlay = Overlay.CONTEXT
    }

    fun handleKey(e: KeyEvent): Boolean {
        // Keys bubbling up from an overlay (menu, channel list, dialogs) are theirs, not ours.
        if (!rootFocused) return false
        val native = e.nativeKeyEvent
        if (e.type == KeyEventType.KeyDown) {
            when (e.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    ok.onDown(native.repeatCount) { openContext(null) }
                    return true
                }
                Key.DirectionUp, Key.ChannelUp, Key.PageUp -> { vm.zap(if (e.key == Key.DirectionUp) -1 else 1); return true }
                Key.DirectionDown, Key.ChannelDown, Key.PageDown -> { vm.zap(if (e.key == Key.DirectionDown) 1 else -1); return true }
                Key.DirectionLeft -> { overlay = Overlay.MENU; return true }
                Key.DirectionRight -> { if (channel != null) overlay = Overlay.MINI_GUIDE; return true }
                Key.Menu -> { openContext(null); return true }
                Key.Info -> { infoExtended = !infoVisible || !infoExtended; infoVisible = infoExtended || !infoVisible; return true }
                Key.Guide -> { nav.openSection(Section.GUIDE); return true }
                Key.LastChannel -> { vm.previousChannel(); return true }
                Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { player.togglePause(); return true }
            }
            digitOf(e.key)?.let { d -> if (number.length < 5) number += d; return true }
        } else if (e.type == KeyEventType.KeyUp) {
            when (e.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    ok.onUp {
                        if (number.isNotEmpty()) { vm.tuneNumber(number.toInt()); number = "" }
                        else if (channels.isNotEmpty()) overlay = Overlay.CHANNELS
                    }
                    return true
                }
            }
        }
        return false
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .onFocusChanged { rootFocused = it.isFocused }
            .focusable()
            .onKeyEvent(::handleKey),
    ) {
        // ---- playback status in the middle of the screen
        val isLive = pstate.request?.kind == PlayKind.LIVE
        when {
            playlist != null && channels.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (val s = sync) {
                    is SyncStatus.Failed -> EmptyState("Couldn't load the playlist", s.message) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton("Retry", { vm.refreshPlaylist() }, primary = true)
                            TvButton("Settings", { nav.openSection(Section.SETTINGS) })
                        }
                    }
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spinner()
                        Spacer(Modifier.height(16.dp))
                        Text((s as? SyncStatus.Running)?.stage ?: "Loading channels…", color = Palette.TextDim)
                    }
                }
            }
            isLive && pstate.status == PlayStatus.ERROR -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Panel(Modifier.widthIn(max = 560.dp)) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Can't play ${channel?.name ?: "this channel"}", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(pstate.error ?: "", color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium)
                        if (pstate.retrying) {
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spinner(size = 14.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Retrying…", color = Palette.TextDim, fontSize = 13.sp)
                            }
                        }
                        if (pstate.softwareHint) {
                            Spacer(Modifier.height(10.dp))
                            Text("Try the software decoder: long-press OK → Video decoder", color = Palette.Accent, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Up/Down to change channel · Long-press OK for options", color = Palette.TextFaint, fontSize = 13.sp)
                    }
                }
            }
            isLive && waiting -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Spinner()
                if (slowStart) {
                    Text("Waiting for the channel…", color = Palette.TextDim, modifier = Modifier.padding(top = 96.dp))
                }
            }
        }

        // ---- info bar
        AnimatedVisibility(
            visible = infoVisible && channel != null && overlay == Overlay.NONE,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            channel?.let { ch ->
                InfoBar(
                    channel = ch,
                    nowNext = nowNext,
                    extended = infoExtended,
                    isFavorite = ch.key in favorites,
                    videoInfo = pstate.videoInfo,
                    showNumber = settings.showChannelNumbers,
                    softwareDecoder = settings.softwareVideo(playlist?.id ?: -1, ch.key),
                )
            }
        }

        // ---- number entry
        if (number.isNotEmpty()) {
            Panel(Modifier.align(Alignment.TopEnd).padding(top = Safe.V, end = Safe.H)) {
                Text(number, fontSize = 48.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
        }

        // ---- sync banner
        val s = sync
        if (s is SyncStatus.Running && channels.isNotEmpty() && overlay == Overlay.NONE) {
            Panel(Modifier.align(Alignment.TopEnd).padding(top = Safe.V, end = Safe.H)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spinner(size = 16.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(s.stage, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
            }
        }

        Toast(toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp))

        // ---- overlays
        when (overlay) {
            Overlay.EXIT -> ExitDialog(onStay = { overlay = Overlay.NONE }, onExit = onExit)
            Overlay.CHANNELS -> ChannelListOverlay(
                vm = vm,
                currentKey = channel?.key,
                initialGroup = currentGroup,
                onTune = { ch, group -> overlay = Overlay.NONE; vm.tune(ch, group) },
                onChannelMenu = { openContext(it) },
                onOpenSideMenu = { overlay = Overlay.MENU },
                onDismiss = { overlay = Overlay.NONE },
            )
            Overlay.MINI_GUIDE -> channel?.let { ch ->
                MiniGuide(
                    vm = vm,
                    channel = ch,
                    onCatchup = { prog ->
                        overlay = Overlay.NONE
                        vm.catchupSession(ch, prog)?.let { nav.push(Route.Player(it)) }
                    },
                    onDismiss = { overlay = Overlay.NONE },
                )
            }
            Overlay.MENU -> Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xAA000000), Color.Transparent)))) {
                SideMenu(
                    current = Section.TV,
                    onSelect = { section -> overlay = Overlay.NONE; nav.openSection(section) },
                    alwaysExpanded = true,
                    playlistName = playlist?.name,
                    requestInitialFocus = true,
                    onClose = { overlay = Overlay.NONE },
                    refresh = rememberRefreshState(vm),
                    onSwitchPlaylist = if (playlists.size > 1) { { overlay = Overlay.NONE; vm.playlistPicker.value = true } } else null,
                )
            }
            Overlay.CONTEXT -> menuChannel?.let { ch ->
                val isFav = ch.key in favorites
                val isCurrent = ch.key == channel?.key
                val options = buildList {
                    add(DialogOption(if (isFav) "Remove from favorites" else "Add to favorites", icon = if (isFav) Icons.Default.Star else Icons.Default.StarBorder) {
                        vm.toggleFavorite(ch); overlay = Overlay.NONE
                    })
                    if (ch.archiveDays > 0) add(DialogOption("Catch-up / schedule", icon = Icons.Default.History) {
                        if (!isCurrent) vm.tune(ch)
                        overlay = Overlay.MINI_GUIDE
                    })
                    if (isCurrent) {
                        add(DialogOption("Audio track", pstate.audioTracks.firstOrNull { it.selected }?.label ?: "Default", Icons.Default.Audiotrack) {
                            playbackDialog = io.github.nishankk18.tuneline.ui.playback.PlaybackDialog.AUDIO; overlay = Overlay.PLAYBACK
                        })
                        add(DialogOption("Subtitles", pstate.textTracks.firstOrNull { it.selected }?.label ?: "Off", Icons.Default.Subtitles) {
                            playbackDialog = io.github.nishankk18.tuneline.ui.playback.PlaybackDialog.SUBTITLES; overlay = Overlay.PLAYBACK
                        })
                        add(DialogOption("Video, aspect & subtitle sync", icon = Icons.Default.AspectRatio) {
                            playbackDialog = io.github.nishankk18.tuneline.ui.playback.PlaybackDialog.MAIN; overlay = Overlay.PLAYBACK
                        })
                        add(DialogOption("Previous channel", icon = Icons.Default.SwapVert) { overlay = Overlay.NONE; vm.previousChannel() })
                        add(DialogOption("Reload stream", icon = Icons.Default.Replay) { overlay = Overlay.NONE; vm.tune(ch) })
                    } else {
                        add(DialogOption("Watch now", icon = Icons.Default.Replay) { overlay = Overlay.NONE; vm.tune(ch) })
                    }
                    add(DialogOption("Multi-view", "Watch 2 or 4 channels at once, starting with this one", Icons.Default.GridView) {
                        overlay = Overlay.NONE
                        nav.push(Route.MultiView(ch.key))
                    })
                    val software = vm.isSoftwareVideo(ch)
                    add(DialogOption("Video decoder", if (software) "Software for this channel" else "Hardware", Icons.Default.Memory) {
                        overlay = Overlay.NONE
                        vm.setSoftwareVideo(ch, !software)
                        showToast(if (software) "${ch.name}: back to the hardware decoder" else "${ch.name}: now using the software decoder")
                    })
                    if (settings.hasPin) {
                        val locked = vm.isGroupLocked(ch.categoryId) || vm.isLocked(ch)
                        add(DialogOption(if (locked) "Unlock this group" else "Lock this group", icon = if (locked) Icons.Default.LockOpen else Icons.Default.Lock) {
                            overlay = Overlay.NONE
                            vm.requestUnlock { vm.toggleGroupLock(ch.categoryId) }
                        })
                    }
                    add(DialogOption("Refresh playlist & guide", icon = Icons.Default.Refresh) { overlay = Overlay.NONE; vm.forceRefresh(); showToast("Refreshing…") })
                }
                OptionsDialog(ch.name, options, onDismiss = { overlay = Overlay.NONE }, subtitle = pstate.videoInfo?.takeIf { isCurrent })
            }
            Overlay.PLAYBACK -> io.github.nishankk18.tuneline.ui.playback.PlaybackDialogs(
                which = playbackDialog,
                controller = player,
                onChange = { playbackDialog = it; if (it == null) overlay = Overlay.NONE },
                title = channel?.name ?: "Playback",
            )
            Overlay.NONE -> Unit
        }
    }
}

private fun digitOf(key: Key): Char? = when (key) {
    Key.Zero, Key.NumPad0 -> '0'
    Key.One, Key.NumPad1 -> '1'
    Key.Two, Key.NumPad2 -> '2'
    Key.Three, Key.NumPad3 -> '3'
    Key.Four, Key.NumPad4 -> '4'
    Key.Five, Key.NumPad5 -> '5'
    Key.Six, Key.NumPad6 -> '6'
    Key.Seven, Key.NumPad7 -> '7'
    Key.Eight, Key.NumPad8 -> '8'
    Key.Nine, Key.NumPad9 -> '9'
    else -> null
}

@Composable
private fun InfoBar(
    channel: ChannelEntity,
    nowNext: NowNext,
    extended: Boolean,
    isFavorite: Boolean,
    videoInfo: String?,
    showNumber: Boolean,
    softwareDecoder: Boolean,
) {
    val fmt = rememberTimeFormatter()
    val now = nowSec()
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Palette.Overlay.copy(alpha = 0.90f), Palette.Overlay.copy(alpha = 0.98f))))
            .padding(start = Safe.H, end = Safe.H, bottom = Safe.V, top = 48.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            ChannelLogo(channel.logo, channel.name, size = 64.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showNumber) {
                        Text(channel.number.toString(), style = MaterialTheme.typography.headlineSmall, color = Palette.Primary)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(channel.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    if (isFavorite) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Default.Star, null, Modifier.size(20.dp), tint = Palette.Warning)
                    }
                    if (channel.archiveDays > 0) {
                        Spacer(Modifier.width(8.dp))
                        Pill("CATCH-UP ${channel.archiveDays}D", color = Palette.Accent.copy(alpha = 0.2f), textColor = Palette.Accent)
                    }
                    videoInfo?.let {
                        Spacer(Modifier.width(8.dp))
                        Pill(it, color = Palette.SurfaceHigh, textColor = Palette.TextDim)
                    }
                    if (softwareDecoder) {
                        Spacer(Modifier.width(8.dp))
                        Pill("SOFTWARE DECODER", color = Color(0x33FBBF24), textColor = Palette.Warning)
                    }
                }
                Spacer(Modifier.height(10.dp))
                val cur = nowNext.now
                if (cur != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${fmt.epoch(cur.start)} – ${fmt.epoch(cur.end)}", color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(140.dp))
                        Text(cur.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        val left = ((cur.end - now) / 60).coerceAtLeast(0)
                        Text("$left min left", color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    ProgressLine((now - cur.start).toFloat() / (cur.end - cur.start).coerceAtLeast(1), Modifier.fillMaxWidth())
                    if (extended && !cur.description.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(cur.description, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text("No programme information", color = Palette.TextFaint, style = MaterialTheme.typography.bodyMedium)
                }
                nowNext.next?.let { nx ->
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Text("Next  ${fmt.epoch(nx.start)}", color = Palette.TextFaint, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(140.dp))
                        Text(nx.title, color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.width(24.dp))
            Text(fmt.epoch(now), style = MaterialTheme.typography.headlineSmall, color = Palette.TextDim)
        }
    }
}
