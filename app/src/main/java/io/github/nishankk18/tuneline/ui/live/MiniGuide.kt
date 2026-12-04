package io.github.nishankk18.tuneline.ui.live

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.ui.components.ChannelLogo
import io.github.nishankk18.tuneline.ui.components.Pill
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.components.dayLabel
import io.github.nishankk18.tuneline.ui.components.epoch
import io.github.nishankk18.tuneline.ui.components.nowSec
import io.github.nishankk18.tuneline.ui.components.rememberTimeFormatter
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe

/** RIGHT on fullscreen: this channel's schedule, with past programmes playable as catch-up. */
@Composable
fun MiniGuide(
    vm: TvViewModel,
    channel: ChannelEntity,
    onCatchup: (ProgrammeEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val fmt = rememberTimeFormatter()
    var programmes by remember { mutableStateOf<List<ProgrammeEntity>?>(null) }
    var focusedId by remember { mutableStateOf<Long?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(channel.key) {
        val now = nowSec()
        val pastDays = channel.archiveDays.coerceIn(0, 7)
        if (pastDays > 0) vm.ensureArchive(channel, pastDays.coerceAtMost(3))
        programmes = vm.programmesFor(channel, now - pastDays * 86_400L - 3600, now + 2 * 86_400L)
    }

    val list = programmes.orEmpty()
    val now = nowSec()
    val currentIndex = list.indexOfFirst { it.start <= now && it.end > now }.let { if (it < 0) list.indexOfFirst { p -> p.start > now } else it }
        .coerceAtLeast(0)

    LaunchedEffect(programmes) {
        if (list.isEmpty()) return@LaunchedEffect
        listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
        repeat(5) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier
                .width(560.dp)
                .fillMaxHeight()
                .background(Brush.horizontalGradient(0f to Palette.Overlay.copy(alpha = 0.6f), 0.08f to Palette.Overlay.copy(alpha = 0.95f), 1f to Palette.Overlay.copy(alpha = 0.98f)))
                .padding(start = 28.dp, end = Safe.H, top = Safe.V, bottom = Safe.V)
                .onKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft) { onDismiss(); true } else false },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(channel.logo, channel.name, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(channel.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (channel.archiveDays > 0) {
                        Text("Catch-up: ${channel.archiveDays} days", style = MaterialTheme.typography.bodySmall, color = Palette.Accent)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            when {
                programmes == null -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { Spinner() }
                list.isEmpty() -> Text("No guide data for this channel.", color = Palette.TextDim)
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).focusRestorer(focus).focusGroup(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    itemsIndexed(list, key = { _, p -> p.rowId }) { i, p -> Column {
                        val prevDay = list.getOrNull(i - 1)?.let { dayLabel(it.start) }
                        val day = dayLabel(p.start)
                        if (day != prevDay) {
                            Text(day, style = MaterialTheme.typography.labelLarge, color = Palette.TextFaint, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp, start = 8.dp))
                        }
                        val live = p.start <= now && p.end > now
                        val catchup = !live && vm.canCatchup(channel, p)
                        val focused = focusedId == p.rowId
                        TvSurface(
                            onClick = {
                                when {
                                    live -> onDismiss()
                                    catchup -> onCatchup(p)
                                    p.start > now -> message = "Starts at ${fmt.epoch(p.start)}"
                                    else -> message = "Not available in the archive"
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .onFocusChanged { if (it.isFocused) { focusedId = p.rowId; message = null } }
                                .then(if (i == currentIndex) Modifier.focusRequester(focus) else Modifier),
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${fmt.epoch(p.start)} – ${fmt.epoch(p.end)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (live) Palette.Live else Palette.TextDim,
                                        maxLines = 1,
                                        modifier = Modifier.width(150.dp),
                                    )
                                    Text(
                                        p.title.ifBlank { "No title" },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                        color = if (p.end < now && !catchup) Palette.TextFaint else Palette.Text,
                                    )
                                    if (live) Pill("LIVE", color = Palette.Live)
                                    if (catchup) Icon(Icons.Default.History, "Catch-up", Modifier.size(18.dp), tint = Palette.Accent)
                                }
                                if (focused && !p.description.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        p.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Palette.TextDim,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    } }
                }
            }
            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Palette.Warning, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
