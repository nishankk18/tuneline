package io.github.nishankk18.tuneline.ui.live

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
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
import io.github.nishankk18.tuneline.data.db.ProgrammeSlim
import io.github.nishankk18.tuneline.ui.components.ChannelLogo
import io.github.nishankk18.tuneline.ui.components.ProgressLine
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.components.nowSec
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce

/** OK on fullscreen: groups on the left, channels with what's on now on the right. */
@OptIn(FlowPreview::class)
@Composable
fun ChannelListOverlay(
    vm: TvViewModel,
    currentKey: String?,
    initialGroup: String,
    onTune: (ChannelEntity, String) -> Unit,
    onChannelMenu: (ChannelEntity) -> Unit,
    onOpenSideMenu: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val groups by vm.groups.collectAsStateWithLifecycle()
    val favorites by vm.favoriteKeys.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val showNumbers = vm.settings.collectAsStateWithLifecycle().value.showChannelNumbers
    var browseGroup by remember { mutableStateOf(initialGroup) }
    val channels by remember(browseGroup) { vm.channelsFor(browseGroup) }.collectAsStateWithLifecycle(initialValue = null)
    val groupLocked = remember(browseGroup, unlocked, groups) { vm.isGroupLocked(browseGroup) }

    val groupFocus = remember { FocusRequester() }
    val channelFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val groupState = rememberLazyListState()
    val listState = remember(browseGroup) { LazyListState() }
    // Non-zero while the channel column should grab focus (on open, and after OK on a group).
    var focusToken by remember { mutableIntStateOf(1) }
    val nowMap = remember(browseGroup) { mutableStateMapOf<String, ProgrammeSlim>() }

    val list = channels.orEmpty()
    val targetIndex = list.indexOfFirst { it.key == currentKey }.coerceAtLeast(0)

    // Scroll to the channel being watched, then focus it once it's composed.
    LaunchedEffect(focusToken, channels) {
        if (focusToken == 0 || channels == null) return@LaunchedEffect
        if (list.isEmpty()) {
            runCatching { groupFocus.requestFocus() }
            focusToken = 0
            return@LaunchedEffect
        }
        listState.scrollToItem((targetIndex - 3).coerceAtLeast(0))
        repeat(6) {
            withFrameNanos { }
            if (runCatching { channelFocus.requestFocus() }.isSuccess) {
                focusToken = 0
                return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(groups.isNotEmpty()) {
        val gi = groups.indexOfFirst { it.id == browseGroup }
        if (gi > 2) groupState.scrollToItem(gi - 2)
    }

    // Load "now playing" lazily for the rows around the viewport.
    LaunchedEffect(list) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.index } }
            .debounce(80)
            .collect { visible ->
                if (visible.isEmpty() || list.isEmpty()) return@collect
                val from = (visible.min() - 10).coerceAtLeast(0)
                val to = (visible.max() + 25).coerceAtMost(list.lastIndex)
                val keys = (from..to).map { list[it].key }.filter { it !in nowMap }
                if (keys.isNotEmpty()) nowMap.putAll(vm.nowPlaying(keys))
            }
    }

    Row(
        Modifier
            .fillMaxSize()
            // The arrows never leave the list: in multi-view the screens behind it are focusable
            // too, and ◀ or the end of the list would land on one of them.
            .focusProperties {
                onExit = {
                    if (requestedFocusDirection in TRAPPED_DIRECTIONS) cancelFocusChange()
                }
            }
            .focusGroup()
            .background(Brush.horizontalGradient(0f to Palette.Overlay.copy(alpha = 0.95f), 0.55f to Palette.Overlay.copy(alpha = 0.85f), 1f to Color.Transparent))
            .padding(start = Safe.H, top = Safe.V, bottom = Safe.V),
    ) {
        // Groups
        LazyColumn(
            state = groupState,
            modifier = Modifier
                .width(250.dp)
                .fillMaxHeight()
                .focusRestorer(groupFocus)
                .onKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft) { onOpenSideMenu(); true } else false
                },
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            itemsIndexed(groups, key = { _, g -> g.id }) { _, g ->
                val selected = g.id == browseGroup
                TvSurface(
                    onClick = {
                        if (vm.isGroupLocked(g.id)) vm.requestUnlock { } else focusToken++
                    },
                    onLongClick = { vm.toggleGroupLock(g.id) },
                    selected = selected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .then(if (selected) Modifier.focusRequester(groupFocus) else Modifier)
                        .onFocusChanged {
                            if (it.isFocused && browseGroup != g.id) browseGroup = g.id
                        },
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            g.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            color = if (selected) Palette.Text else Palette.TextDim,
                        )
                        if (g.locked && !unlocked) Icon(Icons.Default.Lock, null, Modifier.size(16.dp), tint = Palette.TextFaint)
                        g.count?.let { Text(" $it", fontSize = 12.sp, color = Palette.TextFaint) }
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        // Channels. ◀ goes to the groups explicitly: Compose's own search can pick whatever is
        // behind the list instead.
        Box(
            Modifier.width(520.dp).fillMaxHeight().onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown || it.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                if (runCatching { groupFocus.requestFocus() }.isFailure) {
                    // The selected group is scrolled out of view: bring it back, then focus it.
                    scope.launch {
                        groups.indexOfFirst { g -> g.id == browseGroup }.takeIf { i -> i >= 0 }?.let { i -> groupState.scrollToItem(i) }
                        withFrameNanos { }
                        runCatching { groupFocus.requestFocus() }
                    }
                }
                true
            },
        ) {
            when {
                groupLocked -> CenterNote("This group is locked", "Press OK on the group and enter your PIN")
                channels == null -> Unit
                list.isEmpty() -> CenterNote(
                    if (browseGroup == io.github.nishankk18.tuneline.data.repo.Groups.FAVORITES) "No favorites yet" else "No channels here",
                    if (browseGroup == io.github.nishankk18.tuneline.data.repo.Groups.FAVORITES) "Long-press OK on a channel to add it" else null,
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().focusRestorer(channelFocus).focusGroup(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    itemsIndexed(list, key = { _, c -> c.key }) { i, ch ->
                        ChannelRow(
                            channel = ch,
                            now = nowMap[ch.key],
                            isCurrent = ch.key == currentKey,
                            isFavorite = ch.key in favorites,
                            locked = vm.isLocked(ch),
                            showNumber = showNumbers,
                            onClick = { onTune(ch, browseGroup) },
                            onLongClick = { onChannelMenu(ch) },
                            modifier = if (i == targetIndex) Modifier.focusRequester(channelFocus) else Modifier,
                        )
                    }
                }
            }
        }
    }
}

private val TRAPPED_DIRECTIONS = listOf(
    FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down, FocusDirection.Next, FocusDirection.Previous,
)

@Composable
private fun CenterNote(title: String, subtitle: String?) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
    }
}

@Composable
private fun ChannelRow(
    channel: ChannelEntity,
    now: ProgrammeSlim?,
    isCurrent: Boolean,
    isFavorite: Boolean,
    locked: Boolean,
    showNumber: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        selected = isCurrent,
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showNumber) {
                Text(
                    channel.number.toString(),
                    modifier = Modifier.width(46.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) Palette.Primary else Palette.TextDim,
                )
            }
            ChannelLogo(channel.logo, channel.name, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isFavorite) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.Star, null, Modifier.size(14.dp), tint = Palette.Warning)
                    }
                    if (channel.archiveDays > 0) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.History, null, Modifier.size(14.dp), tint = Palette.Accent)
                    }
                    if (locked) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.Lock, null, Modifier.size(14.dp), tint = Palette.TextFaint)
                    }
                }
                if (now != null && !locked) {
                    Text(now.title, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    val t = nowSec()
                    ProgressLine(((t - now.start).toFloat() / (now.end - now.start).coerceAtLeast(1)), Modifier.fillMaxWidth(0.7f), height = 2.dp)
                }
            }
        }
    }
}
