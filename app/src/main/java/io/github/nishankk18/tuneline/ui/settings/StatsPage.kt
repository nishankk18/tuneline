package io.github.nishankk18.tuneline.ui.settings

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.TopItem
import io.github.nishankk18.tuneline.data.repo.StatsPeriod
import io.github.nishankk18.tuneline.data.repo.StatsSnapshot
import io.github.nishankk18.tuneline.data.repo.WatchStats
import io.github.nishankk18.tuneline.ui.components.ToggleChip
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import kotlinx.coroutines.delay
import java.time.format.TextStyle

private val SeriesColor = Color(0xFF4ADE80)

/** Watch time counted on this TV: totals, last 7 days, split, most watched, time of day. */
@Composable
fun StatsPanel(version: Int, onReset: () -> Unit) {
    val c = LocalContext.current.container
    var period by remember { mutableStateOf(StatsPeriod.MONTH) }
    val snap by produceState<StatsSnapshot?>(initialValue = null, period, version) {
        while (true) {
            value = c.stats.snapshot(period)
            delay(30_000)
        }
    }
    Column(Modifier.padding(start = 12.dp, end = 12.dp)) {
        Text(
            "Counted on this TV only and never sent anywhere. Paused and buffering time isn't counted.",
            color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(14.dp))
        val s = snap
        if (s == null) {
            Spinner(size = 28.dp)
            return@Column
        }
        Section {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Total("Today", s.today, Modifier.weight(1f))
                Total("Last 7 days", s.week, Modifier.weight(1f))
                Total("Last 30 days", s.month, Modifier.weight(1f))
                Total("All time", s.all, Modifier.weight(1f))
            }
        }
        if (s.all == 0L) {
            Text("Nothing counted yet. Watch something and come back.", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp))
            return@Column
        }
        Section("Last 7 days") { WeekBars(s.last7) }
        Row(Modifier.padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Below: ", color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium)
            StatsPeriod.entries.forEach { p -> ToggleChip(p.label, p == period) { period = p } }
        }
        Section("What you watch") { Split(s.byType) }
        Section("Most watched") {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TopList("Channels", s.topChannels, Modifier.weight(1f))
                TopList("Movies", s.topMovies, Modifier.weight(1f))
                TopList("Series", s.topSeries, Modifier.weight(1f))
            }
        }
        val span = period.days?.let { "in the last $it days" } ?: "in total"
        Section("When you watch") {
            HourBars(s.byHour)
            Spacer(Modifier.height(4.dp))
            Text(
                period.days?.let { "Watched on ${s.activeDays} of the last $it days" } ?: "Watched on ${plural(s.activeDays, "day")} in total",
                color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium,
            )
        }
        Section("Finished") {
            val parts = listOfNotNull(
                s.moviesFinished.takeIf { it > 0 }?.let { plural(it, "movie") },
                s.episodesFinished.takeIf { it > 0 }?.let { plural(it, "episode") },
            )
            Text(
                if (parts.isEmpty()) "Nothing finished $span" else "${parts.joinToString(" and ")} $span",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Spacer(Modifier.height(6.dp))
        TvButton("Reset stats", onReset, icon = Icons.Default.RestartAlt)
        Spacer(Modifier.height(20.dp))
    }
}

/** A focusable card, so the remote can scroll through the page. */
@Composable
private fun Section(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    TvSurface(
        onClick = {},
        container = Palette.Surface,
        focusedContainer = Palette.SurfaceHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            title?.let {
                Text(it, color = Palette.TextDim, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
            }
            content()
        }
    }
}

@Composable
private fun Total(label: String, seconds: Long, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
        Text(WatchStats.format(seconds), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun WeekBars(days: List<Pair<java.time.LocalDate, Long>>) {
    val locale = LocalConfiguration.current.locales[0]
    val max = days.maxOf { it.second }.coerceAtLeast(60)
    Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { (date, secs) ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(if (secs > 0) WatchStats.format(secs) else "", fontSize = 10.sp, color = Palette.TextDim, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Box(
                    Modifier.fillMaxWidth().height((70f * secs / max).dp.coerceAtLeast(2.dp))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (secs > 0) Palette.Primary else Palette.SurfaceFocus),
                )
                Spacer(Modifier.height(4.dp))
                Text(date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale), fontSize = 11.sp, color = Palette.TextDim)
            }
        }
    }
}

@Composable
private fun Split(byType: Map<ContentType, Long>) {
    val parts = listOf(
        Triple("Live TV", byType[ContentType.LIVE] ?: 0L, Palette.Primary),
        Triple("Movies", byType[ContentType.VOD] ?: 0L, Palette.Warning),
        Triple("Series", byType[ContentType.SERIES] ?: 0L, SeriesColor),
    )
    val total = parts.sumOf { it.second }
    if (total == 0L) {
        Text("Nothing in this period", color = Palette.TextDim)
        return
    }
    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
        parts.filter { it.second > 0 }.forEach { (_, secs, color) -> Box(Modifier.weight(secs.toFloat()).fillMaxHeight().background(color)) }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        parts.forEach { (label, secs, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(10.dp).height(10.dp).clip(RoundedCornerShape(2.dp)).background(color))
                Spacer(Modifier.width(6.dp))
                Text("$label ${Math.round(100.0 * secs / total)}% · ${WatchStats.format(secs)}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TopList(title: String, items: List<TopItem>, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        if (items.isEmpty()) Text("Nothing yet", color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall)
        // Title on its own (up to two lines) with the time under it: the columns are narrow.
        items.forEachIndexed { i, it ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text("${i + 1}.", color = Palette.Primary, fontSize = 13.sp, modifier = Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.title, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(WatchStats.format(it.seconds), fontSize = 11.sp, color = Palette.TextDim, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun HourBars(hours: List<Long>) {
    val max = hours.max().coerceAtLeast(60)
    Row(Modifier.fillMaxWidth().height(70.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        hours.forEach { secs ->
            Box(
                Modifier.weight(1f).height((66f * secs / max).dp.coerceAtLeast(2.dp))
                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                    .background(if (secs > 0) Palette.Primary else Palette.SurfaceFocus),
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth()) {
        listOf("Midnight", "6 am", "Noon", "6 pm").forEach {
            Text(it, fontSize = 11.sp, color = Palette.TextDim, modifier = Modifier.weight(1f))
        }
    }
    val peak = hours.indices.maxBy { hours[it] }
    if (hours[peak] > 0) {
        Spacer(Modifier.height(6.dp))
        val label = when (peak) {
            0 -> "midnight"
            12 -> "noon"
            in 1..11 -> "$peak am"
            else -> "${peak - 12} pm"
        }
        Text("You watch most around $label", style = MaterialTheme.typography.bodyMedium)
    }
}

private fun plural(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"
