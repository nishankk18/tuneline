package io.github.nishankk18.tuneline.ui.search

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import io.github.nishankk18.tuneline.ui.vod.watchLaterNotice
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import io.github.nishankk18.tuneline.data.db.ContentType
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.data.repo.SEARCH_LIMIT
import io.github.nishankk18.tuneline.provider.stalker.StalkerClient
import io.github.nishankk18.tuneline.ui.components.ChannelLogo
import io.github.nishankk18.tuneline.ui.components.SectionTitle
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.components.TvTextField
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Route
import io.github.nishankk18.tuneline.ui.shell.Section
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import io.github.nishankk18.tuneline.ui.vod.PosterCard
import io.github.nishankk18.tuneline.ui.vod.PosterItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private data class Results(
    val channels: List<ChannelEntity> = emptyList(),
    val movies: List<VodEntity> = emptyList(),
    val series: List<SeriesEntity> = emptyList(),
)

private const val CACHE_KEY = "search"

@Suppress("UNCHECKED_CAST")
private fun cachedResults(vm: TvViewModel, key: String): Results? =
    (vm.screenCache[CACHE_KEY] as? Pair<String, Results>)?.takeIf { it.first == key }?.second

private val PosterWidth = 140.dp
private val ChannelWidth = 220.dp
private val Gap = 14.dp
private val StartPad = 16.dp

/**
 * One search across the catalog. Movies and Series are searched by default; each can be switched
 * off, and Live TV can be switched on. A single kind of result shows as a full grid, several kinds
 * as one row each.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(vm: TvViewModel, nav: Navigator) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val p = playlist ?: return
    val favMovies by remember(p.id) { c.db.user().observeFavoriteKeys(p.id, ContentType.VOD) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val favSeries by remember(p.id) { c.db.user().observeFavoriteKeys(p.id, ContentType.SERIES) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val laterMovies by remember(p.id) { c.vod.watchLaterKeys(p.id, ContentType.VOD) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val laterSeries by remember(p.id) { c.vod.watchLaterKeys(p.id, ContentType.SERIES) }.collectAsStateWithLifecycle(initialValue = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var movies by rememberSaveable { mutableStateOf(true) }
    var series by rememberSaveable { mutableStateOf(true) }
    var live by rememberSaveable { mutableStateOf(false) }
    // The result that opened a details page ("m:<id>" / "s:<id>"); focus returns to it on BACK.
    var lastOpened by rememberSaveable { mutableStateOf<String?>(null) }
    // Collected, so results refresh when the parental PIN is entered while searching.
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val searchKey = "${p.id}|${query.trim()}|$movies|$series|$live|$unlocked"
    // Results of the last search live in the view model, so coming back from a result is instant.
    var results by remember { mutableStateOf(cachedResults(vm, searchKey) ?: Results()) }
    var searching by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }
    val firstChip = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    val settings by vm.settings.collectAsStateWithLifecycle()
    // Set by the keyboard's Search key: focus moves to the first result once there is one.
    var submitted by remember { mutableStateOf(false) }
    /** Remembers the query being looked at (from the keyboard's Search key, or moving into the results). */
    fun rememberQuery() {
        val q = query.trim()
        if (q.length >= 2 && settings.recentSearches.firstOrNull() != q) scope.launch { c.settings.addRecentSearch(q) }
    }

    BackHandler { nav.openSection(Section.TV) }
    // Opening Search fresh means typing: start in the box with the keyboard up.
    val startTyping = remember { lastOpened == null && query.isEmpty() }
    LaunchedEffect(Unit) {
        val back = lastOpened
        if (back == null) {
            if (!startTyping) runCatching { fieldFocus.requestFocus() }
            return@LaunchedEffect
        }
        repeat(3) { withFrameNanos { } }
        lastOpened = null
        if (runCatching { restoreFocus.requestFocus() }.isFailure) runCatching { fieldFocus.requestFocus() }
    }
    LaunchedEffect(searchKey) {
        val q = query.trim()
        if (q.length < 2) {
            results = Results()
            return@LaunchedEffect
        }
        cachedResults(vm, searchKey)?.let {
            results = it
            return@LaunchedEffect
        }
        delay(400)
        searching = true
        try {
            val hideAdult = vm.settings.value.hasPin && !unlocked
            results = coroutineScope {
                val m = async { if (movies) c.vod.searchMovies(p, q).filter { !(it.adult && hideAdult) } else emptyList() }
                val s = async { if (series) c.vod.searchSeries(p, q).filter { !(it.adult && hideAdult) } else emptyList() }
                val l = async { if (live) c.live.search(p.id, q).filter { !vm.isLocked(it) } else emptyList() }
                Results(channels = l.await(), movies = m.await(), series = s.await())
            }
            vm.screenCache[CACHE_KEY] = searchKey to results
        } finally {
            searching = false
        }
    }

    LaunchedEffect(submitted, results, searching) {
        if (!submitted || searching) return@LaunchedEffect
        if (results.movies.isEmpty() && results.series.isEmpty() && results.channels.isEmpty()) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { firstResult.requestFocus() }
        submitted = false
    }

    // Switching a kind off hides its results right away; switching one on searches again.
    val showMovies = movies && results.movies.isNotEmpty()
    val showSeries = series && results.series.isNotEmpty()
    val showLive = live && results.channels.isNotEmpty()
    val grid = listOf(showMovies, showSeries, showLive).count { it } == 1
    val kinds = listOfNotNull("movies".takeIf { movies }, "series".takeIf { series }, "channels".takeIf { live })
    fun spoken(conj: String) = when (kinds.size) {
        0 -> "everything"
        1 -> kinds[0]
        else -> kinds.dropLast(1).joinToString(", ") + " $conj " + kinds.last()
    }
    fun restoreMod(key: String) = if (key == lastOpened) Modifier.focusRequester(restoreFocus) else Modifier

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rowWidth = maxWidth - StartPad - Safe.H
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = StartPad, end = Safe.H, top = Safe.V, bottom = 40.dp),
        ) {
            item(key = "field") {
                Row(verticalAlignment = Alignment.Bottom) {
                    TvTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = "Search ${spoken("and")}",
                        placeholder = "Type at least 2 letters",
                        imeAction = ImeAction.Search,
                        onImeAction = {
                            rememberQuery()
                            submitted = true
                        },
                        autoEdit = startTyping,
                        modifier = Modifier.width(560.dp).focusRequester(fieldFocus),
                    )
                    Spacer(Modifier.width(16.dp))
                    if (searching) Spinner(size = 28.dp)
                }
            }
            item(key = "scopes") {
                // At least one kind stays selected, otherwise there is nothing to search.
                val selected = listOf(movies, series, live).count { it }
                // Coming down from the search box always lands on the first chip (then the last one used).
                Row(
                    Modifier.padding(top = 16.dp, bottom = 12.dp).focusRestorer(firstChip).focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ScopeChip("Movies", movies, Modifier.focusRequester(firstChip)) { if (!movies || selected > 1) movies = !movies }
                    ScopeChip("Series", series) { if (!series || selected > 1) series = !series }
                    ScopeChip("Live TV", live) { if (!live || selected > 1) live = !live }
                }
            }
            if (query.trim().length < 2 && settings.recentSearches.isNotEmpty()) {
                item(key = "recent") {
                    Column(Modifier.padding(top = 8.dp)) {
                        SectionTitle("Recent searches")
                        FlowRow(
                            Modifier.padding(top = 8.dp, start = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            settings.recentSearches.forEach { q ->
                                RecentChip(q, Icons.Default.History) { query = q }
                            }
                            RecentChip("Clear", Icons.Default.Close) { scope.launch { c.settings.clearRecentSearches() } }
                        }
                    }
                }
            }
            // The first card of the first block: where the keyboard's Search key sends focus.
            val firstKind = when {
                showMovies -> "movies"
                showSeries -> "series"
                showLive -> "channels"
                else -> null
            }
            fun firstMod(kind: String, index: Int) = if (kind == firstKind && index == 0) Modifier.focusRequester(firstResult) else Modifier
            fun resultFocus() = Modifier.onFocusChanged { if (it.hasFocus) rememberQuery() }
            if (showMovies) section("movies", "Movies", results.movies, grid, rowWidth, PosterWidth, { it.id }) { v, mod ->
                PosterCard(
                    PosterItem(v.id, v.name, v.poster, v.year, v.rating),
                    favorite = v.id in favMovies,
                    watchLater = v.id in laterMovies,
                    onClick = {
                        lastOpened = "m:${v.id}"
                        if (v.container == StalkerClient.SERIES_IN_VOD) {
                            nav.push(Route.SeriesDetails(SeriesEntity(p.id, v.id, StalkerClient.SERIES_IN_VOD, v.name, v.poster, v.rating, v.year, v.plot, streamRef = v.streamRef)))
                        } else nav.push(Route.VodDetails(v))
                    },
                    onLongClick = {
                        scope.launch {
                            c.vod.cacheForFavorites(v)
                            vm.notify(watchLaterNotice(v.name, c.vod.toggleWatchLater(p.id, v.id, ContentType.VOD)))
                        }
                    },
                    modifier = mod.then(restoreMod("m:${v.id}")).then(firstMod("movies", results.movies.indexOf(v))).then(resultFocus()),
                )
            }
            if (showSeries) section("series", "Series", results.series, grid, rowWidth, PosterWidth, { it.id }) { s, mod ->
                PosterCard(
                    PosterItem(s.id, s.name, s.poster, s.year, s.rating),
                    favorite = s.id in favSeries,
                    watchLater = s.id in laterSeries,
                    onClick = { lastOpened = "s:${s.id}"; nav.push(Route.SeriesDetails(s)) },
                    onLongClick = {
                        scope.launch {
                            c.vod.cacheForFavorites(s)
                            vm.notify(watchLaterNotice(s.name, c.vod.toggleWatchLater(p.id, s.id, ContentType.SERIES)))
                        }
                    },
                    modifier = mod.then(restoreMod("s:${s.id}")).then(firstMod("series", results.series.indexOf(s))).then(resultFocus()),
                )
            }
            if (showLive) section("channels", "Live TV", results.channels, grid, rowWidth, ChannelWidth, { it.key }) { ch, mod ->
                TvSurface(
                    // Watch on top of Search: BACK comes back to these results.
                    onClick = { rememberQuery(); vm.tune(ch); nav.push(Route.Live) },
                    container = Palette.Surface,
                    focusedScale = 1.04f,
                    modifier = mod.then(firstMod("channels", results.channels.indexOf(ch))).then(resultFocus()),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        ChannelLogo(ch.logo, ch.name, size = 48.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(ch.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Channel ${ch.number}", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
                    }
                }
            }
            if (query.trim().length >= 2 && !searching && !showMovies && !showSeries && !showLive) {
                item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                        Text("No ${spoken("or")} match “${query.trim()}”", color = Palette.TextDim, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

/** A titled block of results: a wrapped grid when it is the only block, otherwise one scrolling row. */
private fun <T> LazyListScope.section(
    key: String,
    title: String,
    list: List<T>,
    grid: Boolean,
    rowWidth: Dp,
    cellWidth: Dp,
    itemKey: (T) -> Any,
    card: @Composable (T, Modifier) -> Unit,
) {
    val count = if (list.size >= SEARCH_LIMIT) "${list.size}+" else "${list.size}"
    item(key = "$key-title") { SectionTitle("$title ($count)", Modifier.padding(top = 8.dp)) }
    if (grid) {
        val cols = ((rowWidth + Gap) / (cellWidth + Gap)).toInt().coerceAtLeast(2)
        val rows = list.chunked(cols)
        items(rows.size, key = { "$key-row-$it" }) { r ->
            Row(Modifier.padding(vertical = 8.dp, horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                rows[r].forEach { card(it, Modifier.width(cellWidth)) }
            }
        }
    } else {
        item(key = "$key-row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Gap), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                items(list, key = itemKey) { card(it, Modifier.width(cellWidth)) }
            }
        }
    }
}

/** A recent search (or Clear) as a pill. */
@Composable
private fun RecentChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    TvSurface(
        onClick = onClick,
        modifier = Modifier.height(40.dp),
        shape = RoundedCornerShape(20.dp),
        container = Palette.SurfaceHigh,
        focusedContainer = Palette.SurfaceFocus,
        focusedScale = 1.05f,
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = Palette.TextDim)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

@Composable
private fun ScopeChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    TvSurface(
        onClick = onToggle,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(20.dp),
        container = if (selected) Palette.PrimaryDeep else Palette.SurfaceHigh,
        focusedContainer = if (selected) Palette.Primary else Palette.SurfaceFocus,
        focusedScale = 1.05f,
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, style = MaterialTheme.typography.titleSmall)
        }
    }
}
