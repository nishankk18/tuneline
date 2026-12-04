package io.github.nishankk18.tuneline.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.data.sync.SyncStatus
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.theme.Palette

private data class MenuItem(val section: Section, val label: String, val icon: ImageVector)

private val ITEMS = listOf(
    MenuItem(Section.RANDOM, "Random", Icons.Default.Shuffle),
    MenuItem(Section.TV, "Live TV", Icons.Default.LiveTv),
    MenuItem(Section.MULTIVIEW, "Multi-view", Icons.Default.GridView),
    MenuItem(Section.GUIDE, "TV Guide", Icons.AutoMirrored.Filled.ViewList),
    MenuItem(Section.MOVIES, "Movies", Icons.Default.Movie),
    MenuItem(Section.SERIES, "Series", Icons.Default.VideoLibrary),
    MenuItem(Section.SEARCH, "Search", Icons.Default.Search),
    MenuItem(Section.SETTINGS, "Settings", Icons.Default.Settings),
)

val RailCollapsedWidth = 76.dp
private val RailExpandedWidth = 260.dp

/** The "Refresh" row at the top of the menu. [detail] is the sync stage or when it last ran. */
data class RefreshState(val running: Boolean, val detail: String?, val onRefresh: () -> Unit)

@Composable
fun rememberRefreshState(vm: TvViewModel): RefreshState {
    val sync by vm.syncStatus.collectAsStateWithLifecycle()
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val s = sync
    val last = playlist?.lastCatalogSync ?: 0
    return RefreshState(
        running = s is SyncStatus.Running,
        detail = when {
            s is SyncStatus.Running -> s.stage
            s is SyncStatus.Failed -> "Last refresh failed"
            last > 0 -> "Updated ${ago(last)}"
            else -> null
        },
        onRefresh = vm::forceRefresh,
    )
}

private fun ago(ms: Long): String {
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 24 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} d ago"
    }
}

/**
 * TiviMate-style side menu. As a rail ([alwaysExpanded] = false) it shows icons and widens with
 * labels when it gets focus; on Live TV it is opened as an overlay that is always expanded.
 */
@Composable
fun SideMenu(
    current: Section,
    onSelect: (Section) -> Unit,
    modifier: Modifier = Modifier,
    alwaysExpanded: Boolean = false,
    playlistName: String? = null,
    requestInitialFocus: Boolean = false,
    onClose: (() -> Unit)? = null,
    refresh: RefreshState? = null,
    /** Shown as a "switch playlist" button in the header when there's more than one playlist. */
    onSwitchPlaylist: (() -> Unit)? = null,
) {
    var hasFocus by remember { mutableStateOf(false) }
    val expanded = alwaysExpanded || hasFocus
    val width by animateDpAsState(if (expanded) RailExpandedWidth else RailCollapsedWidth, label = "rail")
    val currentFocus = remember { FocusRequester() }

    if (onClose != null) BackHandler(onBack = onClose)

    Box(
        modifier
            .fillMaxHeight()
            .width(width)
            .background(
                if (expanded) Brush.horizontalGradient(listOf(Palette.Overlay.copy(alpha = 0.98f), Palette.Overlay.copy(alpha = 0.94f)))
                else Brush.horizontalGradient(listOf(Palette.Overlay.copy(alpha = 0.90f), Palette.Overlay.copy(alpha = 0.70f)))
            )
            .onFocusChanged { hasFocus = it.hasFocus }
            .onKeyEvent {
                // RIGHT from the menu closes the overlay variant.
                if (onClose != null && it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight) {
                    onClose(); true
                } else false
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                // Eight rows must fit a 1080p TV; scrolling is only a safety net for big font settings.
                .verticalScroll(rememberScrollState())
                .padding(vertical = 18.dp, horizontal = 12.dp)
                .focusRestorer(currentFocus)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (onSwitchPlaylist != null) {
                TvSurface(onClick = onSwitchPlaylist, modifier = Modifier.fillMaxWidth().height(44.dp), focusedContainer = Palette.PrimaryDeep) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SwapHoriz, "Switch playlist", Modifier.size(24.dp), tint = LocalContentColor.current.copy(alpha = 0.8f))
                        if (expanded) {
                            Spacer(Modifier.width(16.dp))
                            Text(
                                playlistName ?: "IPTV",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Default.ArrowDropDown, null, Modifier.size(22.dp))
                        }
                    }
                }
            } else {
                Box(Modifier.height(40.dp).padding(start = 14.dp), contentAlignment = Alignment.CenterStart) {
                    if (expanded) {
                        Text(
                            playlistName ?: "IPTV",
                            style = MaterialTheme.typography.titleMedium,
                            color = Palette.TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            refresh?.let { r ->
                RefreshRow(r, expanded)
                Spacer(Modifier.height(4.dp))
            }
            ITEMS.forEach { item ->
                val selected = item.section == current
                TvSurface(
                    onClick = { onSelect(item.section) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .then(if (selected) Modifier.focusRequester(currentFocus) else Modifier),
                    selected = selected,
                    focusedContainer = Palette.PrimaryDeep,
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            item.icon, item.label,
                            modifier = Modifier.size(26.dp),
                            tint = if (selected) Palette.Primary else Palette.Text,
                        )
                        if (expanded) {
                            Spacer(Modifier.width(16.dp))
                            Text(item.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (requestInitialFocus) {
        LaunchedEffect(Unit) { runCatching { currentFocus.requestFocus() } }
    }
}

@Composable
private fun RefreshRow(r: RefreshState, expanded: Boolean) {
    TvSurface(
        onClick = r.onRefresh,
        modifier = Modifier.fillMaxWidth().height(46.dp),
        focusedContainer = Palette.PrimaryDeep,
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            val spin = if (r.running) {
                val t = rememberInfiniteTransition(label = "refresh")
                t.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "spin")
            } else null
            Icon(
                Icons.Default.Refresh, "Refresh",
                modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = spin?.value ?: 0f },
                tint = if (r.running) Palette.Accent else Palette.Text,
            )
            if (expanded) {
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(if (r.running) "Refreshing…" else "Refresh", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    r.detail?.let {
                        // Follows the row's content colour so it stays readable on the focused highlight.
                        Text(it, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
