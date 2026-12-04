package io.github.nishankk18.tuneline.ui.guide

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeSlim
import io.github.nishankk18.tuneline.player.PlayerController
import io.github.nishankk18.tuneline.ui.components.ChannelLogo
import io.github.nishankk18.tuneline.ui.components.DialogOption
import io.github.nishankk18.tuneline.ui.components.OptionsDialog
import io.github.nishankk18.tuneline.ui.components.Pill
import io.github.nishankk18.tuneline.ui.components.Toast
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.components.dayLabel
import io.github.nishankk18.tuneline.ui.components.epoch
import io.github.nishankk18.tuneline.ui.components.nowSec
import io.github.nishankk18.tuneline.ui.components.rememberTimeFormatter
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Route
import io.github.nishankk18.tuneline.ui.shell.Section
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/** Size of the live preview window in the top-right corner of the guide. */
val GuidePreviewWidth = 304.dp
val GuidePreviewHeight = 171.dp

private val ChannelColumn = 230.dp
private val RowHeight = 50.dp
private val DpPerMinute = 4.6.dp
private const val HALF_HOUR = 1800L

private fun floorHalfHour(t: Long) = t - (t % HALF_HOUR)

@OptIn(FlowPreview::class)
@Composable
fun GuideScreen(vm: TvViewModel, player: PlayerController, nav: Navigator) {
    val fmt = rememberTimeFormatter()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val groups by vm.groups.collectAsStateWithLifecycle()
    val favorites by vm.favoriteKeys.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    // The preview window shows the current channel even when arriving from Movies/Series/Random,
    // which release the stream.
    LaunchedEffect(Unit) { vm.ensureLivePlaying() }

    // Saveable so returning from catch-up lands on the same group, row and time.
    var groupId by rememberSaveable { mutableStateOf(vm.currentGroupId.value) }
    // Each list is tagged with its group, and a list from another group counts as "not loaded":
    // otherwise the row picked below is computed against the previous group's rows (e.g. row
    // 10115 of "All channels" in a 111-channel group), leaving nothing selected.
    val loaded by produceState<Pair<String, List<ChannelEntity>>?>(initialValue = null, groupId) {
        vm.channelsFor(groupId).collect { value = groupId to it }
    }
    val channelsOrNull = loaded?.takeIf { it.first == groupId }?.second
    val channels = channelsOrNull.orEmpty()

    val now = nowSec()
    val minStart = floorHalfHour(now - (channels.maxOfOrNull { it.archiveDays } ?: 0).coerceAtMost(7) * 86_400L)
        .coerceAtMost(floorHalfHour(now) - HALF_HOUR)
    var row by rememberSaveable { mutableIntStateOf(0) }
    /** The group [row] was picked for; differs from [groupId] until the new group is set up. */
    var rowGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var cursor by rememberSaveable { mutableLongStateOf(now) }
    var windowStart by rememberSaveable { mutableLongStateOf(floorHalfHour(now) - HALF_HOUR) }
    var spanSec by remember { mutableLongStateOf(2 * 3600L) }
    val programmes = remember(groupId) { mutableStateMapOf<String, List<ProgrammeSlim>>() }
    var details by remember { mutableStateOf<ProgrammeEntity?>(null) }
    var showGroups by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<ChannelEntity?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var toastCount by remember { mutableIntStateOf(0) }
    fun showToast(text: String) {
        toast = text
        toastCount++
    }
    val ok = remember { io.github.nishankk18.tuneline.ui.components.OkPress() }
    val listState = rememberLazyListState()
    val gridFocus = remember { FocusRequester() }
    var gridFocused by remember { mutableStateOf(false) }

    BackHandler { nav.openSection(Section.TV) }

    // Start on the channel being watched, or the top of a newly picked group. The picker dialog may
    // still hold focus for a frame or two, so wait for it to go before taking focus.
    LaunchedEffect(channelsOrNull != null, groupId) {
        if (channels.isEmpty()) return@LaunchedEffect
        // Back from catch-up (same group): keep the row. New screen or new group: the watched channel.
        if (rowGroup != groupId || row !in channels.indices) {
            row = channels.indexOfFirst { it.key == current?.key }.coerceAtLeast(0)
            rowGroup = groupId
        }
        listState.scrollToItem((row - 1).coerceAtLeast(0))
        repeat(3) { androidx.compose.runtime.withFrameNanos { } }
        runCatching { gridFocus.requestFocus() }
    }
    // Counted per message so a repeated message still disappears.
    LaunchedEffect(toastCount) { if (toast != null) { delay(2500); toast = null } }

    // Load programmes for the rows around the viewport and the visible time window.
    LaunchedEffect(channels, windowStart, spanSec) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.layoutInfo.visibleItemsInfo.size }
            .debounce(120)
            .collectLatest { (first, count) ->
                if (channels.isEmpty()) return@collectLatest
                val from = (first - 8).coerceAtLeast(0)
                val to = (first + count + 16).coerceAtMost(channels.lastIndex)
                val keys = channels.subList(from, to + 1).map { it.key }
                val loaded = vm.guideWindow(keys, windowStart - 3 * 3600, windowStart + spanSec + 3 * 3600).groupBy { it.channelKey }
                keys.forEach { k -> programmes[k] = loaded[k].orEmpty() }
            }
    }

    fun progsFor(i: Int): List<ProgrammeSlim> = channels.getOrNull(i)?.let { programmes[it.key] }.orEmpty()
    fun focusedProg(i: Int = row): ProgrammeSlim? = progsFor(i).firstOrNull { cursor >= it.start && cursor < it.end }

    // Details for the focused cell (description is not part of the slim projection).
    val focusedRowId = focusedProg()?.rowId
    LaunchedEffect(focusedRowId) {
        details = null
        if (focusedRowId != null) {
            delay(150)
            details = vm.programme(focusedRowId)
        }
    }

    fun ensureRowVisible(target: Int) {
        scope.launch {
            val info = listState.layoutInfo.visibleItemsInfo
            if (info.isEmpty()) return@launch
            val firstFull = listState.firstVisibleItemIndex
            val visibleCount = info.size - 1
            if (target < firstFull) listState.scrollToItem(target)
            else if (target >= firstFull + visibleCount) listState.scrollToItem((target - visibleCount + 1).coerceAtLeast(0))
        }
    }

    fun moveTime(forward: Boolean) {
        val cur = focusedProg()
        val progs = progsFor(row)
        if (forward) {
            val next = if (cur != null) progs.firstOrNull { it.start >= cur.end } else progs.firstOrNull { it.start > cursor }
            cursor = when {
                next != null && next.start - cursor <= 6 * 3600 -> next.start
                cur != null -> cur.end
                else -> floorHalfHour(cursor) + HALF_HOUR
            }
            val windowEnd = windowStart + spanSec
            if (cursor >= windowEnd - HALF_HOUR) windowStart = floorHalfHour(cursor) - HALF_HOUR
        } else {
            val prev = if (cur != null) progs.lastOrNull { it.end <= cur.start } else progs.lastOrNull { it.end <= cursor }
            val target = when {
                prev != null && cursor - prev.end <= 6 * 3600 -> prev.start
                cur != null && cur.start < windowStart -> windowStart - HALF_HOUR
                else -> floorHalfHour(cursor - 1)
            }
            if (target < minStart) {
                // Nothing further back: hand focus to the side menu.
                focusManager.moveFocus(FocusDirection.Left)
                return
            }
            cursor = maxOf(target, minStart)
            if (cursor < windowStart) windowStart = maxOf(minStart, floorHalfHour(cursor))
            // Keep the cursor inside what's visible when a long programme starts off-screen.
            if (cursor < windowStart) cursor = windowStart
        }
    }

    fun activate(i: Int) {
        val ch = channels.getOrNull(i) ?: return
        val p = focusedProg(i)
        val t = nowSec()
        when {
            p == null || (p.start <= t && p.end > t) -> {
                // Full screen on top of the guide: BACK comes back to this spot.
                if (current?.key == ch.key && player.state.value.request?.id == "live:${ch.key}") nav.push(Route.Live)
                else vm.tune(ch, groupId)
            }
            p.end <= t -> scope.launch {
                val full = vm.programme(p.rowId) ?: return@launch
                if (vm.canCatchup(ch, full)) vm.catchupSession(ch, full)?.let { nav.push(Route.Player(it)) }
                else showToast("Not available in the archive")
            }
            else -> showToast("Starts ${dayLabel(p.start).lowercase()} at ${fmt.epoch(p.start)}")
        }
    }

    fun handleKey(e: KeyEvent): Boolean {
        if (e.type == KeyEventType.KeyDown) {
            when (e.key) {
                Key.DirectionRight -> { moveTime(true); return true }
                Key.DirectionLeft -> { moveTime(false); return true }
                Key.DirectionDown -> {
                    if (row < channels.lastIndex) { row++; ensureRowVisible(row) }
                    return true
                }
                Key.DirectionUp -> {
                    if (row > 0) { row--; ensureRowVisible(row); return true }
                    return false // let focus move up to the header controls
                }
                Key.ChannelDown, Key.PageDown -> {
                    row = (row + 8).coerceAtMost(channels.lastIndex); ensureRowVisible(row); return true
                }
                Key.ChannelUp, Key.PageUp -> {
                    row = (row - 8).coerceAtLeast(0); ensureRowVisible(row); return true
                }
                Key.MediaFastForward -> { cursor += 3 * 3600; windowStart = floorHalfHour(cursor) - HALF_HOUR; return true }
                Key.MediaRewind -> {
                    cursor = maxOf(minStart, cursor - 3 * 3600); windowStart = maxOf(minStart, floorHalfHour(cursor) - HALF_HOUR); return true
                }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    ok.onDown(e.nativeKeyEvent.repeatCount) { menuFor = channels.getOrNull(row) }
                    return true
                }
                Key.Menu -> { menuFor = channels.getOrNull(row); return true }
            }
        } else if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
            ok.onUp { activate(row) }
            return true
        }
        return false
    }

    Column(Modifier.fillMaxSize().padding(top = Safe.V, end = Safe.H, bottom = 12.dp)) {
        // ---- header: focused programme details + space for the preview window
        Row(Modifier.fillMaxWidth().height(GuidePreviewHeight)) {
            Column(Modifier.weight(1f).padding(start = 24.dp, end = 24.dp)) {
                val ch = channels.getOrNull(row)
                val p = focusedProg()
                Text(ch?.name ?: "TV Guide", style = MaterialTheme.typography.titleMedium, color = Palette.Primary, maxLines = 1)
                Spacer(Modifier.height(6.dp))
                Text(
                    p?.title ?: if (ch != null) "No programme information" else "",
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (p != null) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${dayLabel(p.start)}  ${fmt.epoch(p.start)} – ${fmt.epoch(p.end)}", color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium)
                        val t = nowSec()
                        if (p.start <= t && p.end > t) { Spacer(Modifier.width(10.dp)); Pill("LIVE", color = Palette.Live) }
                        if (ch != null && p.end <= t && ch.archiveDays > 0 && p.start >= t - ch.archiveDays * 86_400L) {
                            Spacer(Modifier.width(10.dp)); Pill("CATCH-UP", color = Palette.Accent.copy(alpha = 0.2f), textColor = Palette.Accent)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        details?.takeIf { it.rowId == p.rowId }?.description.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.TextDim,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(GuidePreviewWidth))
        }
        Spacer(Modifier.height(8.dp))

        // ---- grid
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 12.dp)) {
            val gridWidth = maxWidth - ChannelColumn
            val newSpan = ((gridWidth.value / DpPerMinute.value) * 60).toLong()
            if (newSpan != spanSec && newSpan > 0) spanSec = newSpan
            val windowEnd = windowStart + spanSec

            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(40.dp)) {
                    TimeRuler(windowStart, windowEnd, fmt)
                    // Group picker + day live in the ruler's channel-column corner.
                    Row(Modifier.width(ChannelColumn).fillMaxHeight().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvSurface(
                            onClick = { showGroups = true },
                            container = Palette.SurfaceHigh,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.weight(1f).height(36.dp),
                        ) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp))
                                Text(
                                    groups.firstOrNull { it.id == groupId }?.name ?: "All channels",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(dayLabel(cursor), style = MaterialTheme.typography.labelLarge, color = Palette.TextDim, maxLines = 1)
                    }
                }
                Box(Modifier.weight(1f)) {
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(gridFocus)
                            .onFocusChanged { gridFocused = it.isFocused }
                            .focusable()
                            .onKeyEvent(::handleKey),
                    ) {
                        itemsIndexed(channels, key = { _, c -> c.key }) { i, ch ->
                            GuideRow(
                                channel = ch,
                                programmes = programmes[ch.key],
                                windowStart = windowStart,
                                windowEnd = windowEnd,
                                rowFocused = gridFocused && i == row,
                                focusedRowId = if (gridFocused && i == row) focusedProg(i)?.rowId else null,
                                isPlaying = ch.key == current?.key,
                                isFavorite = ch.key in favorites,
                                showNumber = settings.showChannelNumbers,
                                fmt = fmt,
                            )
                        }
                    }
                    // Now line
                    val t = nowSec()
                    if (t in windowStart until windowEnd) {
                        val x = ChannelColumn + DpPerMinute * ((t - windowStart) / 60f)
                        Box(Modifier.offset(x = x).width(2.dp).fillMaxHeight().background(Palette.Live.copy(alpha = 0.8f)))
                    }
                    if (channelsOrNull != null && channels.isEmpty()) {
                        Text("No channels in this group", color = Palette.TextDim, modifier = Modifier.align(Alignment.Center))
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { Toast(toast, Modifier.padding(bottom = 40.dp)) }

    if (showGroups) {
        OptionsDialog(
            "Channel group",
            groups.map { g ->
                DialogOption(g.name, subtitle = g.count?.let { "$it channels" }, selected = g.id == groupId) {
                    showGroups = false
                    if (vm.isGroupLocked(g.id)) vm.requestUnlock { groupId = g.id } else groupId = g.id
                }
            },
            onDismiss = { showGroups = false },
        )
    }
    menuFor?.let { ch ->
        val fav = ch.key in favorites
        OptionsDialog(
            ch.name,
            listOf(
                DialogOption("Watch", onClick = { menuFor = null; vm.tune(ch, groupId) }),
                DialogOption("Watch fullscreen", onClick = { menuFor = null; vm.tune(ch, groupId); nav.push(Route.Live) }),
                DialogOption(if (fav) "Remove from favorites" else "Add to favorites") { menuFor = null; vm.toggleFavorite(ch) },
                // Google TV remotes have no channel/page keys, so the group picker must be reachable from here.
                DialogOption("Channel groups…") { menuFor = null; showGroups = true },
            ),
            onDismiss = { menuFor = null },
        )
    }
    LaunchedEffect(showGroups, menuFor, channels.isNotEmpty()) {
        if (!showGroups && menuFor == null && channels.isNotEmpty()) {
            repeat(3) { androidx.compose.runtime.withFrameNanos { } }
            runCatching { gridFocus.requestFocus() }
        }
    }
}

@Composable
private fun TimeRuler(start: Long, end: Long, fmt: java.time.format.DateTimeFormatter) {
    Box(Modifier.fillMaxSize()) {
        var t = start
        while (t < end) {
            val x = ChannelColumn + DpPerMinute * ((t - start) / 60f)
            Text(
                fmt.epoch(t),
                style = MaterialTheme.typography.labelMedium,
                color = Palette.TextDim,
                modifier = Modifier.offset(x = x + 6.dp).align(Alignment.CenterStart),
            )
            Box(Modifier.offset(x = x).width(1.dp).fillMaxHeight().background(Palette.Divider))
            t += HALF_HOUR
        }
    }
}

@Composable
private fun GuideRow(
    channel: ChannelEntity,
    programmes: List<ProgrammeSlim>?,
    windowStart: Long,
    windowEnd: Long,
    rowFocused: Boolean,
    focusedRowId: Long?,
    isPlaying: Boolean,
    isFavorite: Boolean,
    showNumber: Boolean,
    fmt: java.time.format.DateTimeFormatter,
) {
    val t = nowSec()
    Row(Modifier.fillMaxWidth().height(RowHeight).padding(vertical = 2.dp)) {
        // Channel cell
        Row(
            Modifier
                .width(ChannelColumn)
                .fillMaxHeight()
                .padding(end = 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (rowFocused) Palette.SurfaceFocus else Palette.Surface)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showNumber) {
                // Five-digit numbers (10115) must stay on one line.
                Text(channel.number.toString(), fontSize = 13.sp, maxLines = 1, softWrap = false, color = if (isPlaying) Palette.Primary else Palette.TextDim, modifier = Modifier.width(44.dp))
            }
            ChannelLogo(channel.logo, channel.name, size = 30.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                channel.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                color = if (isPlaying) Palette.Primary else Palette.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isFavorite) Icon(Icons.Default.Star, null, Modifier.size(12.dp), tint = Palette.Warning)
        }
        // Programme strip
        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
            val visible = programmes?.filter { it.end > windowStart && it.start < windowEnd }.orEmpty()
            if (visible.isEmpty()) {
                ProgrammeCell(
                    title = if (programmes == null) "" else "No information",
                    time = null,
                    x = 0.dp,
                    width = DpPerMinute * ((windowEnd - windowStart) / 60f),
                    focused = rowFocused,
                    live = false,
                    past = false,
                    archive = false,
                )
            } else {
                visible.forEach { p ->
                    val s = maxOf(p.start, windowStart)
                    val e = minOf(p.end, windowEnd)
                    val past = p.end <= t
                    ProgrammeCell(
                        title = p.title,
                        time = if (p.start >= windowStart) fmt.epoch(p.start) else null,
                        x = DpPerMinute * ((s - windowStart) / 60f),
                        width = DpPerMinute * ((e - s) / 60f),
                        focused = p.rowId == focusedRowId,
                        live = p.start <= t && p.end > t,
                        past = past,
                        archive = past && channel.archiveDays > 0 && p.start >= t - channel.archiveDays * 86_400L,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgrammeCell(
    title: String,
    time: String?,
    x: Dp,
    width: Dp,
    focused: Boolean,
    live: Boolean,
    past: Boolean,
    archive: Boolean,
) {
    val bg = when {
        focused -> Palette.PrimaryDeep
        live -> Palette.SurfaceHigh
        else -> Palette.Surface
    }
    Box(
        Modifier
            .offset(x = x)
            .width(width)
            .fillMaxHeight()
            .padding(horizontal = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .then(if (focused) Modifier.border(2.dp, Palette.Primary, RoundedCornerShape(6.dp)) else Modifier)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (width > 24.dp) {
            Column(verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (archive) {
                        Icon(Icons.Default.History, null, Modifier.size(12.dp), tint = Palette.Accent)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (live || focused) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (past && !archive && !focused) Palette.TextFaint else Palette.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (time != null && width > 70.dp) {
                    Text(time, fontSize = 11.sp, color = if (focused) Palette.Text else Palette.TextFaint, maxLines = 1)
                }
            }
        }
    }
}
