package io.github.nishankk18.tuneline.ui.vod

import io.github.nishankk18.tuneline.data.db.PlaylistType
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import android.util.Log
import android.os.SystemClock
import io.github.nishankk18.tuneline.data.meta.MetaTitle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.ProgressEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.data.repo.Groups
import io.github.nishankk18.tuneline.data.repo.watchState
import io.github.nishankk18.tuneline.data.repo.seriesWatch
import io.github.nishankk18.tuneline.data.repo.fraction
import io.github.nishankk18.tuneline.data.repo.WatchState
import io.github.nishankk18.tuneline.data.repo.SeriesWatch
import io.github.nishankk18.tuneline.provider.stalker.StalkerClient
import io.github.nishankk18.tuneline.ui.components.EmptyState
import io.github.nishankk18.tuneline.ui.components.ProgressLine
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Route
import io.github.nishankk18.tuneline.ui.shell.Section
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import io.github.nishankk18.tuneline.provider.VodDetails
import kotlinx.coroutines.withTimeoutOrNull

private const val CONTINUE = "__continue__"

private data class VodCategory(val id: String, val name: String, val locked: Boolean)

/** A row in the category rail: a fixed list, a group header, a category inside a group, or a plain category. */
private class RailRow(
    val key: String,
    /** What the grid shows while this row has focus; null = nothing changes (a group header on a portal). */
    val id: String?,
    val label: String,
    val selected: Boolean,
    val locked: Boolean,
    val indent: Boolean = false,
    val header: Boolean = false,
    /** Null = not a group that opens. */
    val expanded: Boolean? = null,
    val count: Int? = null,
    val onClick: () -> Unit,
)

private const val GROUP_PREFIX = "grp:"

private val loggedGroupings = HashSet<Int>()

/** A poster for either a movie or a series. */
data class PosterItem(
    val key: String,
    val title: String,
    val poster: String?,
    val year: String?,
    val rating: String?,
    val progress: Float? = null,
    val badge: WatchState = WatchState.NONE,
)

/** Movies and Series browser: category rail + paged poster grid. */
@Composable
fun VodBrowserScreen(type: ContentType, vm: TvViewModel, nav: Navigator) {
    val c = LocalContext.current.container
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val p = playlist ?: return
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    BackHandler { nav.openSection(Section.TV) }

    val categoriesRaw by remember(p.id, type) { c.vod.categories(p.id, type) }.collectAsStateWithLifecycle(initialValue = null)
    // Watch progress is kept on this TV (the provider doesn't track it), so this works for every provider.
    val specials = remember(type) {
        listOf(
            VodCategory(Groups.FAVORITES, "Favorites", false),
            VodCategory(CONTINUE, "Continue watching", false),
            VodCategory(Groups.WATCH_LATER, "Watch later", false),
            VodCategory(Groups.ALL, if (type == ContentType.VOD) "Recently added" else "All series", false),
        )
    }
    val visibleRaw = remember(categoriesRaw, unlocked) { categoriesRaw.orEmpty().filter { !it.hidden || unlocked } }
    val lockedIds = remember(visibleRaw) { visibleRaw.filter { it.locked }.map { it.category.id }.toSet() }
    // A long provider list is grouped: a language per row ("English" opens to 4K, 2026, 2025 …),
    // then Collections, Kids & family, Sports and so on. Short lists stay as they are.
    val groups = remember(visibleRaw) {
        if (visibleRaw.size < CategoryGroups.MIN_TO_GROUP) null
        else CategoryGroups.build(visibleRaw.map { CategoryGroups.Input(it.category.id, it.category.name) }, series = type == ContentType.SERIES)
    }
    // Where each category went, once per distinct list, to check the grouping against a provider (names only).
    LaunchedEffect(groups) {
        val g = groups ?: return@LaunchedEffect
        if (!loggedGroupings.add(g.hashCode())) return@LaunchedEffect
        val names = visibleRaw.associate { it.category.id to it.category.name }
        g.forEach { group -> group.entries.forEach { e -> Log.i("VodGroups", "${type.name}: ${names[e.id]} → ${group.title} / ${e.label}") } }
    }
    // "All English" lists every English category at once, from the database; a portal loads
    // each category from the network, so there a group just opens to its categories.
    val mergeable = p.type != PlaylistType.STALKER
    var expanded by rememberSaveable(type) { mutableStateOf<String?>(null) }
    var focusedCat by rememberSaveable(type) { mutableStateOf(Groups.ALL) }
    var selectedCat by rememberSaveable(type) { mutableStateOf(Groups.ALL) }
    fun groupOf(id: String) = groups?.firstOrNull { GROUP_PREFIX + it.key == id }
    // Opening on a category inside a group (coming back to Movies): show that group open.
    LaunchedEffect(groups) {
        if (expanded == null) expanded = groups?.firstOrNull { g -> g.entries.size > 1 && g.entries.any { it.id == selectedCat } }?.key
    }
    /** The categories a group row stands for, minus locked ones until the PIN is entered. */
    val members: List<String>? = groupOf(selectedCat)?.entries?.map { it.id }?.filter { !(settings.hasPin && !unlocked && it in lockedIds) }
    // The poster that opened a details page; focus goes back to it on return.
    var lastOpened by rememberSaveable(type) { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedCat) {
        delay(350)
        selectedCat = focusedCat
    }
    val catLocked = settings.hasPin && !unlocked &&
        (groupOf(selectedCat)?.entries?.all { it.id in lockedIds } ?: (selectedCat in lockedIds))
    val firstCat = remember { FocusRequester() }
    LaunchedEffect(categoriesRaw != null) { if (categoriesRaw != null && lastOpened == null) runCatching { firstCat.requestFocus() } }
    // Spotlight: the focused title's artwork behind everything, its facts above the grid.
    val spotlight = remember(type) { SpotlightState() }
    val focusedItem = if (catLocked) null else spotlight.item
    var details by remember { mutableStateOf<VodDetails?>(null) }
    var backdrop by remember { mutableStateOf<List<SpotlightImage>>(emptyList()) }
    LaunchedEffect(focusedItem?.key) {
        details = null
        val item = focusedItem
        if (item == null) {
            // Moving between categories: keep the old picture briefly instead of flashing black.
            delay(700)
            backdrop = emptyList()
            return@LaunchedEffect
        }
        // Wait for focus to settle so scrolling past posters doesn't fetch each one.
        delay(300)
        val fetch = async { withTimeoutOrNull(6_000) { spotlightDetails(c, p, item) } }
        withTimeoutOrNull(1_000) { fetch.join() }
        // A slow provider: don't leave the previous title's picture behind this one meanwhile.
        if (!fetch.isCompleted) backdrop = listOfNotNull(item.backdrop).map { SpotlightImage(it, poster = false) }
        val d = fetch.await()
        details = d
        // Wide artwork first; else the poster (the grid's copy first, as it's known to load).
        backdrop = listOfNotNull(d?.backdrop, item.backdrop).distinct().map { SpotlightImage(it, poster = false) } +
            listOfNotNull(item.poster, d?.poster).distinct().map { SpotlightImage(it, poster = true) }
    }
    val restore = GridRestore(
        key = lastOpened,
        onOpen = { lastOpened = it },
        onRestored = { ok ->
            lastOpened = null
            if (!ok) runCatching { firstCat.requestFocus() }
        },
        onItemsGone = { runCatching { firstCat.requestFocus() } },
    )

    Box(Modifier.fillMaxSize()) {
    SpotlightBackdrop(backdrop, Modifier.matchParentSize())
    // Keep the category list and the grid on dark ground; the artwork shows top-right.
    Box(
        Modifier.matchParentSize().background(
            Brush.horizontalGradient(
                0f to Palette.Overlay.copy(alpha = 0.97f),
                0.27f to Palette.Overlay.copy(alpha = 0.88f),
                0.55f to Palette.Overlay.copy(alpha = 0.45f),
                1f to Palette.Overlay.copy(alpha = 0.25f),
            ),
        ),
    )
    Box(
        Modifier.matchParentSize().background(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.36f to Palette.Overlay.copy(alpha = 0.2f),
                0.52f to Palette.Overlay.copy(alpha = 0.78f),
                1f to Palette.Overlay.copy(alpha = 0.96f),
            ),
        ),
    )
    Row(Modifier.fillMaxSize().padding(top = Safe.V, end = Safe.H)) {
        fun select(id: String, locked: Boolean) {
            if (locked && settings.hasPin && !unlocked) vm.requestUnlock { selectedCat = id } else selectedCat = id
        }
        val rows = buildList {
            specials.forEach { cat -> add(RailRow("s:${cat.id}", cat.id, cat.name, cat.id == selectedCat, locked = false) { selectedCat = cat.id }) }
            if (groups == null) {
                visibleRaw.forEach { r ->
                    val id = r.category.id
                    add(RailRow("c:$id", id, r.category.name, id == selectedCat, r.locked && !unlocked) { select(id, r.locked) })
                }
            } else groups.forEach { g ->
                val ids = g.entries.map { it.id }
                val allLocked = ids.all { it in lockedIds }
                if (ids.size == 1) {
                    val id = ids[0]
                    add(RailRow("h:${g.key}", id, g.title, id == selectedCat, allLocked && !unlocked, header = true) { select(id, allLocked) })
                } else {
                    val gid = if (mergeable) GROUP_PREFIX + g.key else null
                    val open = expanded == g.key
                    // Focusing the header shows the whole group; OK opens it to its categories.
                    add(
                        RailRow(
                            "h:${g.key}", gid, g.title,
                            selected = (gid != null && selectedCat == gid) || (!open && selectedCat in ids),
                            locked = allLocked && !unlocked, header = true, expanded = open, count = ids.size,
                        ) {
                            if (open) expanded = null else {
                                expanded = g.key
                                gid?.let { select(it, allLocked) }
                            }
                        },
                    )
                    if (open) g.entries.forEach { e ->
                        val locked = e.id in lockedIds
                        add(RailRow("e:${e.id}", e.id, e.label, e.id == selectedCat, locked && !unlocked, indent = true) { select(e.id, locked) })
                    }
                }
            }
        }
        // Where focus returns to: the selected row, or the closed group it's in.
        val anchorKey = rows.firstOrNull { it.id == selectedCat }?.key
            ?: groups?.firstOrNull { g -> g.entries.any { it.id == selectedCat } }?.let { "h:${it.key}" }
        // Category column
        LazyColumn(
            Modifier.width(240.dp).fillMaxHeight().focusRestorer(firstCat),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
        ) {
            item {
                Text(
                    if (type == ContentType.VOD) "Movies" else "Series",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(start = 12.dp, bottom = 12.dp),
                )
            }
            items(rows, key = { it.key }) { row ->
                TvSurface(
                    onClick = row.onClick,
                    selected = row.selected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (row.indent) 14.dp else 0.dp, top = 2.dp, bottom = 2.dp)
                        .then(if (row.key == anchorKey) Modifier.focusRequester(firstCat) else Modifier)
                        .onFocusChanged { if (it.isFocused) row.id?.let { id -> focusedCat = id } },
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = if (row.indent) 9.dp else 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            row.label,
                            style = if (row.indent) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
                            fontWeight = if (row.header) FontWeight.SemiBold else null,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (row.selected) Palette.Text else Palette.TextDim,
                            modifier = Modifier.weight(1f),
                        )
                        if (row.locked) Icon(Icons.Default.Lock, null, Modifier.size(14.dp), tint = Palette.TextFaint)
                        row.count?.let {
                            Spacer(Modifier.width(6.dp))
                            Text("$it", fontSize = 12.sp, color = Palette.TextFaint)
                        }
                        row.expanded?.let { open ->
                            Icon(
                                if (open) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                if (open) "Close" else "Open",
                                Modifier.size(18.dp),
                                tint = Palette.TextFaint,
                            )
                        }
                    }
                }
            }
        }
        // Grid. Removing the focused poster (last favorite, a cleared Continue watching entry)
        // leaves nothing to focus, and focus would fall out to the side rail; the grid reports
        // that through onItemsGone, and focus returns to the current category instead.
        Column(Modifier.weight(1f).fillMaxHeight()) {
            SpotlightInfo(focusedItem, details, Modifier.fillMaxWidth().height(SpotlightHeight))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    catLocked -> EmptyState("Locked", "Press OK on the category and enter your PIN", Modifier.align(Alignment.Center))
                    selectedCat == CONTINUE -> ContinueGrid(type, p, vm, nav, restore, spotlight)
                    type == ContentType.VOD -> MoviesGrid(p, selectedCat, members, vm, nav, restore, spotlight)
                    else -> SeriesGrid(p, selectedCat, members, vm, nav, restore, spotlight)
                }
            }
        }
    }
    }
}

@Composable
private fun MoviesGrid(p: PlaylistEntity, categoryId: String, members: List<String>?, vm: TvViewModel, nav: Navigator, restore: GridRestore, spotlight: SpotlightState) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val favKeys by remember(p.id) { c.db.user().observeFavoriteKeys(p.id, ContentType.VOD) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val progress by remember(p.id) { c.vod.progress(p.id, ContentType.VOD) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val progressMap = remember(progress) { progress.associateBy { it.itemKey } }
    val laterKeys by remember(p.id) { c.vod.watchLaterKeys(p.id, ContentType.VOD) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val flow = remember(p.id, categoryId, members) {
        vm.pager(ContentType.VOD, "${p.id}/$categoryId/${members?.hashCode()}") { c.vod.movies(p, categoryId, members = members) }
    }
    val items = flow.collectAsLazyPagingItems()
    PosterGrid(
        count = items.itemCount,
        key = { i -> items.itemSnapshotList.getOrNull(i)?.id ?: "slot-$i" },
        item = { i ->
            items.at(i)?.let {
                val pr = progressMap[it.id]
                val state = pr?.watchState() ?: WatchState.NONE
                PosterItem(it.id, it.name, it.poster, it.year, it.rating, pr?.fraction()?.takeIf { state == WatchState.IN_PROGRESS }, state)
            }
        },
        restore = restore,
        loading = items.loadState.refresh is LoadState.Loading,
        error = (items.loadState.refresh as? LoadState.Error)?.error?.message,
        favorites = favKeys.toSet(),
        onClick = { i ->
            items.at(i)?.let { vod ->
                restore.onOpen(vod.id)
                if (vod.container == StalkerClient.SERIES_IN_VOD) {
                    nav.push(Route.SeriesDetails(SeriesEntity(p.id, vod.id, StalkerClient.SERIES_IN_VOD, vod.name, vod.poster, vod.rating, vod.year, vod.plot, streamRef = vod.streamRef)))
                } else nav.push(Route.VodDetails(vod))
            }
        },
        onLongClick = { i ->
            items.at(i)?.let { vod ->
                scope.launch {
                    c.vod.cacheForFavorites(vod)
                    vm.notify(watchLaterNotice(vod.name, c.vod.toggleWatchLater(p.id, vod.id, ContentType.VOD)))
                }
            }
        },
        watchLater = laterKeys.toSet(),
        holdRemoves = categoryId == Groups.WATCH_LATER,
        empty = emptyText(categoryId, "movie"),
        onFocused = { i -> spotlight.item = items.at(i)?.let { SpotlightItem.of(it) } },
    )
}

@Composable
private fun SeriesGrid(p: PlaylistEntity, categoryId: String, members: List<String>?, vm: TvViewModel, nav: Navigator, restore: GridRestore, spotlight: SpotlightState) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val favKeys by remember(p.id) { c.db.user().observeFavoriteKeys(p.id, ContentType.SERIES) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val watch = rememberSeriesWatch(p.id)
    val laterKeys by remember(p.id) { c.vod.watchLaterKeys(p.id, ContentType.SERIES) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val flow = remember(p.id, categoryId, members) {
        vm.pager(ContentType.SERIES, "${p.id}/$categoryId/${members?.hashCode()}") { c.vod.series(p, categoryId, members = members) }
    }
    val items = flow.collectAsLazyPagingItems()
    PosterGrid(
        count = items.itemCount,
        key = { i -> items.itemSnapshotList.getOrNull(i)?.id ?: "slot-$i" },
        item = { i -> items.at(i)?.let { PosterItem(it.id, it.name, it.poster, it.year, it.rating, badge = watch[it.id]?.state ?: WatchState.NONE) } },
        restore = restore,
        loading = items.loadState.refresh is LoadState.Loading,
        error = (items.loadState.refresh as? LoadState.Error)?.error?.message,
        favorites = favKeys.toSet(),
        onClick = { i -> items.at(i)?.let { restore.onOpen(it.id); nav.push(Route.SeriesDetails(it)) } },
        onLongClick = { i ->
            items.at(i)?.let { s ->
                scope.launch {
                    c.vod.cacheForFavorites(s)
                    vm.notify(watchLaterNotice(s.name, c.vod.toggleWatchLater(p.id, s.id, ContentType.SERIES)))
                }
            }
        },
        watchLater = laterKeys.toSet(),
        holdRemoves = categoryId == Groups.WATCH_LATER,
        empty = emptyText(categoryId, "series"),
        onFocused = { i -> spotlight.item = items.at(i)?.let { SpotlightItem.of(it) } },
    )
}

private fun emptyText(categoryId: String, noun: String): Pair<String, String?> = when (categoryId) {
    Groups.FAVORITES -> "No favorite ${if (noun == "movie") "movies" else "series"} yet" to "Open a $noun and choose Add to favorites"
    Groups.WATCH_LATER -> "Nothing saved for later" to "Hold OK on any poster for 3 seconds to save it here"
    else -> "Nothing here" to null
}

@Composable
private fun rememberSeriesWatch(playlistId: Long): Map<String, SeriesWatch> = rememberSeriesWatchOrNull(playlistId).orEmpty()

/** Null until the watch progress has loaded. */
@Composable
private fun rememberSeriesWatchOrNull(playlistId: Long): Map<String, SeriesWatch>? {
    val c = LocalContext.current.container
    val progress by remember(playlistId) { c.vod.progress(playlistId, ContentType.SERIES) }
        .collectAsStateWithLifecycle<List<ProgressEntity>?>(initialValue = null)
    val counts by remember(playlistId) { c.vod.episodeCounts(playlistId) }.collectAsStateWithLifecycle(initialValue = emptyMap())
    return remember(progress, counts) { progress?.let { seriesWatch(it, counts) } }
}

/**
 * Movies stopped part-way, and series with an unfinished run (one tile per series, its latest
 * episode). Long-press removes an entry.
 */
@Composable
private fun ContinueGrid(type: ContentType, p: PlaylistEntity, vm: TvViewModel, nav: Navigator, restore: GridRestore, spotlight: SpotlightState) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val progressOrNull by remember(p.id, type) { c.vod.progress(p.id, type) }
        .collectAsStateWithLifecycle<List<ProgressEntity>?>(initialValue = null)
    val progress = progressOrNull.orEmpty()
    val watchOrNull = if (type == ContentType.SERIES) rememberSeriesWatchOrNull(p.id) else null
    val watch = watchOrNull.orEmpty()
    // Not "empty" before the data has arrived, or coming back here would give up on the poster.
    val loaded = if (type == ContentType.SERIES) watchOrNull != null else progressOrNull != null
    val entries: List<ProgressEntity> = remember(progress, watch) {
        if (type == ContentType.VOD) progress.filter { it.watchState() == WatchState.IN_PROGRESS }.sortedByDescending { it.updatedAt }
        else watch.values.filter { it.state == WatchState.IN_PROGRESS }.sortedByDescending { it.latest.updatedAt }.map { it.latest }
    }
    val seriesIds = remember(entries) { if (type == ContentType.SERIES) entries.map { it.itemKey.substringBefore('/') } else emptyList() }
    val seriesInfo by produceState(emptyMap<String, SeriesEntity>(), seriesIds) { value = c.vod.seriesByIds(p.id, seriesIds) }

    fun keyOf(e: ProgressEntity) = if (type == ContentType.SERIES) e.itemKey.substringBefore('/') else e.itemKey
    PosterGrid(
        count = entries.size,
        key = { keyOf(entries[it]) },
        item = { i ->
            val e = entries[i]
            val state = e.watchState()
            val left = (e.durationMs - e.positionMs).takeIf { e.durationMs > 0 && it > 0 }?.let { "${(it / 60_000).coerceAtLeast(1)} min left" }
            if (type == ContentType.VOD) {
                PosterItem(e.itemKey, e.title, e.poster, left, null, e.fraction())
            } else {
                val s = seriesInfo[keyOf(e)]
                val ep = e.title.substringAfterLast(" · ", "").replace(Regex("""S(\d+)E(\d+)"""), "S$1 E$2")
                val line = when {
                    state == WatchState.WATCHED -> "Watched $ep · next up"
                    left != null -> "$ep · $left"
                    else -> ep
                }
                PosterItem(keyOf(e), s?.name ?: e.title.substringBeforeLast(" · "), s?.poster ?: e.poster, line, s?.rating,
                    e.fraction().takeIf { state == WatchState.IN_PROGRESS })
            }
        },
        restore = restore,
        loading = !loaded,
        error = null,
        favorites = emptySet(),
        onClick = { i ->
            val e = entries[i]
            restore.onOpen(keyOf(e))
            scope.launch {
                if (type == ContentType.VOD) c.vod.vod(p.id, e.itemKey)?.let { nav.push(Route.VodDetails(it)) }
                else c.vod.seriesById(p.id, keyOf(e))?.let { nav.push(Route.SeriesDetails(it)) }
            }
        },
        onLongClick = { i ->
            val e = entries[i]
            val name = if (type == ContentType.SERIES) seriesInfo[keyOf(e)]?.name ?: e.title.substringBeforeLast(" · ") else e.title
            scope.launch {
                if (type == ContentType.VOD) c.vod.clearProgress(p.id, type, e.itemKey) else c.vod.clearSeriesProgress(p.id, keyOf(e))
                vm.notify("Removed “${MetaTitle.parse(name).title}” from Continue watching")
            }
        },
        holdMode = HoldMode.REMOVE_CONTINUE,
        holdRemoves = true,
        empty = "Nothing to continue yet" to
            (if (type == ContentType.VOD) "Movies you stop part-way through show up here" else "Series you're in the middle of show up here"),
        onFocused = { i ->
            spotlight.item = entries.getOrNull(i)?.let { e ->
                if (type == ContentType.VOD) SpotlightItem("m:${e.itemKey}", e.title, e.poster, vodId = e.itemKey)
                else seriesInfo[keyOf(e)]?.let { SpotlightItem.of(it) } ?: SpotlightItem("s:${keyOf(e)}", e.title.substringBeforeLast(" · "), e.poster)
            }
        },
    )
}

/** Puts focus back on the poster that opened a details page once the grid shows it again. */
class GridRestore(
    val key: String?,
    val onOpen: (String) -> Unit,
    val onRestored: (Boolean) -> Unit,
    /** The grid had focus and its focused item went away. */
    val onItemsGone: () -> Unit = {},
)

@Composable
fun PosterGrid(
    count: Int,
    key: ((Int) -> Any)?,
    item: (Int) -> PosterItem?,
    restore: GridRestore? = null,
    loading: Boolean,
    error: String?,
    favorites: Set<String>,
    onClick: (Int) -> Unit,
    onLongClick: (Int) -> Unit,
    empty: Pair<String, String?>,
    /** Called with the focused poster's index; with 0 when the list appears, -1 when it's empty. */
    onFocused: ((Int) -> Unit)? = null,
    watchLater: Set<String> = emptySet(),
    holdMode: HoldMode = HoldMode.WATCH_LATER,
    /** A hold takes the poster out of this list (Watch later, Continue watching). */
    holdRemoves: Boolean = false,
) {
    var gridFocused by remember { mutableStateOf(false) }
    // When the grid last lost focus: removing the focused poster drops focus before the list
    // reports the smaller count (Compose moves it to the side menu meanwhile).
    var lostFocusAt by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    val firstKey = if (count > 0) key?.invoke(0) else null
    LaunchedEffect(firstKey, count == 0) {
        if (count == 0) onFocused?.invoke(-1) else if (!gridFocused) onFocused?.invoke(0)
    }
    // Back from a title that's no longer in this list (say, taken out of Watch later on its page):
    // there's nothing to restore focus to, so hand it back to the categories.
    val emptyRestoreKey = restore?.key
    if (emptyRestoreKey != null && count == 0 && !loading && error == null) {
        LaunchedEffect(emptyRestoreKey) {
            repeat(3) { withFrameNanos { } }
            restore.onRestored(false)
        }
    }
    // When the last item goes, the grid below leaves composition with focus inside it.
    var hadItemsFocused by remember { mutableStateOf(false) }
    LaunchedEffect(count == 0) {
        if (count == 0 && hadItemsFocused) {
            hadItemsFocused = false
            withFrameNanos { }
            restore?.onItemsGone?.invoke()
        }
    }
    when {
        count == 0 && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
        count == 0 && error != null -> EmptyState("Couldn't load", error, Modifier.fillMaxSize())
        count == 0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(empty.first, empty.second) }
        else -> {
            val restoreFocus = remember { FocusRequester() }
            val restoreKey = restore?.key
            var lastCount by remember { mutableIntStateOf(count) }
            var lastFocused by remember { mutableIntStateOf(0) }
            // The poster that takes over when the focused one is removed (e.g. by a hold).
            val refocus = remember { FocusRequester() }
            var refocusAt by remember { mutableIntStateOf(-1) }
            LaunchedEffect(count) {
                // The list shrank while a poster had focus and that poster is gone: move to the one
                // that took its place, so several can be removed in a row; else back to the categories.
                val justLost = !gridFocused && SystemClock.uptimeMillis() - lostFocusAt < 500
                if (count < lastCount && (gridFocused || justLost)) {
                    withFrameNanos { }
                    if (!gridFocused) {
                        refocusAt = lastFocused.coerceAtMost(count - 1)
                        repeat(2) { withFrameNanos { } }
                        runCatching { refocus.requestFocus() }
                        refocusAt = -1
                        withFrameNanos { }
                        if (!gridFocused) restore?.onItemsGone?.invoke()
                    }
                }
                lastCount = count
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 8.dp, top = 8.dp, bottom = 32.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize().onFocusChanged {
                    if (!it.hasFocus && gridFocused) lostFocusAt = SystemClock.uptimeMillis()
                    gridFocused = it.hasFocus
                    if (it.hasFocus) hadItemsFocused = true
                },
            ) {
                items(count, key = key) { i ->
                    val it = item(i)
                    if (it == null) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(Palette.Surface))
                    } else {
                        PosterCard(
                            it, it.key in favorites, onClick = { onClick(i) },
                            onLongClick = {
                                if (holdRemoves && count > 1) {
                                    // Hand focus to the poster that takes this one's place before it goes,
                                    // so it never drops out of the grid; the removal waits one frame for that.
                                    val target = if (i + 1 < count) i + 1 else i - 1
                                    scope.launch {
                                        refocusAt = target
                                        withFrameNanos { }
                                        runCatching { refocus.requestFocus() }
                                        refocusAt = -1
                                        onLongClick(i)
                                    }
                                } else onLongClick(i)
                            },
                            watchLater = it.key in watchLater, holdMode = holdMode,
                            modifier = (if (restoreKey != null && it.key == restoreKey) Modifier.focusRequester(restoreFocus) else Modifier)
                                .then(if (i == refocusAt) Modifier.focusRequester(refocus) else Modifier)
                                .onFocusChanged { f ->
                                    if (f.hasFocus) {
                                        lastFocused = i
                                        onFocused?.invoke(i)
                                    }
                                },
                        )
                    }
                }
            }
            if (restore != null && restoreKey != null) {
                LaunchedEffect(restoreKey) {
                    // The grid restores its scroll position on the first layout; give it a few frames.
                    repeat(3) { withFrameNanos { } }
                    restore.onRestored(runCatching { restoreFocus.requestFocus() }.isSuccess)
                }
            }
        }
    }
}

/** What holding OK on a poster does. */
enum class HoldMode { WATCH_LATER, REMOVE_CONTINUE }

/** OK held this long on a poster runs its hold action. */
private const val HOLD_MS = 3_000L

/** Released before this, OK is a normal press; after it the hold ring shows and letting go cancels. */
private const val TAP_MS = 450L

@Composable
fun PosterCard(
    item: PosterItem,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    watchLater: Boolean = false,
    holdMode: HoldMode = HoldMode.WATCH_LATER,
) {
    // OK is handled here rather than by the Surface: a short press opens, a 3-second hold runs the
    // hold action, and letting go in between cancels. Presses are timed with the app's own clock:
    // the Google TV phone remote (like adb) sends key events without real timestamps, and keying
    // on those made every poster ignore it.
    var pressedAt by remember { mutableLongStateOf(0L) } // when OK went down on this poster; 0 = no press
    var fired by remember { mutableStateOf(false) }
    val hold = remember { Animatable(0f) }
    val onHold by rememberUpdatedState(onLongClick)
    LaunchedEffect(pressedAt) {
        hold.snapTo(0f)
        if (pressedAt == 0L) return@LaunchedEffect
        delay(TAP_MS)
        hold.animateTo(1f, tween((HOLD_MS - TAP_MS).toInt(), easing = LinearEasing))
        fired = true
        onHold()
    }
    Column(modifier) {
        TvSurface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                // Focus moved away mid-hold (a D-pad ring is easy to nudge): that hold is over.
                .onFocusChanged { if (!it.hasFocus) pressedAt = 0L }
                .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!ok) return@onPreviewKeyEvent false
                val native = e.nativeKeyEvent
                when (e.type) {
                    KeyEventType.KeyDown -> if (native.repeatCount == 0) {
                        fired = false
                        pressedAt = SystemClock.uptimeMillis()
                    }
                    KeyEventType.KeyUp -> {
                        val start = pressedAt
                        pressedAt = 0L
                        // No press on this poster (it began on one that was just removed): nothing to do.
                        if (start != 0L && !fired) {
                            // The remote's own timing when it has one, so a busy moment can't stretch a tap
                            // into a cancelled hold; the clock otherwise.
                            val held = if (native.downTime > 0 && native.eventTime > native.downTime) native.eventTime - native.downTime
                            else SystemClock.uptimeMillis() - start
                            if (held < TAP_MS) onClick()
                        }
                    }
                }
                true
            },
            container = Palette.Surface,
            focusedContainer = Palette.SurfaceHigh,
            focusedScale = 1.07f,
        ) {
            var failed by remember(item.poster) { mutableStateOf(false) }
            if (item.poster.isNullOrBlank() || failed) {
                Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, color = Palette.TextDim, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            } else {
                AsyncImage(
                    // Sized by the layout (pixel-exact at any screen density), never upscaled.
                    model = item.poster,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    onError = { failed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // Rating on top, the bookmark and star under it: a row of all three ran under the
            // "Continue"/"Watched" tag on narrow posters.
            Column(
                Modifier.align(Alignment.TopEnd).padding(6.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item.rating?.toDoubleOrNull()?.takeIf { it > 0 }?.let {
                    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                        Text("%.1f".format(it), fontSize = 11.sp, color = Palette.Warning)
                    }
                }
                if (watchLater) CornerIcon(Icons.Default.Bookmark, Color.White)
                if (favorite) CornerIcon(Icons.Default.Star, Palette.Warning)
            }
            WatchBadge(item.badge, Modifier.align(Alignment.TopStart).padding(6.dp))
            item.progress?.takeIf { it > 0.01f }?.let {
                ProgressLine(it, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp), height = 3.dp)
            }
            if (pressedAt != 0L && !fired && hold.value > 0f) {
                val (label, icon) = when {
                    holdMode == HoldMode.REMOVE_CONTINUE -> "Remove from Continue watching" to Icons.Default.RemoveCircleOutline
                    watchLater -> "Remove from Watch later" to Icons.Default.BookmarkRemove
                    else -> "Add to Watch later" to Icons.Default.BookmarkAdd
                }
                HoldRing(hold.value, label, icon)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.year?.let { Text(it, fontSize = 12.sp, color = Palette.TextFaint) }
    }
}

@Composable
private fun CornerIcon(icon: ImageVector, tint: Color) {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000)).padding(2.dp)) {
        Icon(icon, null, Modifier.size(14.dp), tint = tint)
    }
}

/** Fills over the 3-second hold; letting go before it's full cancels. */
@Composable
private fun BoxScope.HoldRing(progress: Float, label: String, icon: ImageVector) {
    Box(Modifier.matchParentSize().background(Color(0xBF000000)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
            Box(contentAlignment = Alignment.Center) {
                val ring = Palette.Primary
                Canvas(Modifier.size(52.dp)) {
                    val w = 4.dp.toPx()
                    val topLeft = Offset(w / 2, w / 2)
                    val arc = Size(size.width - w, size.height - w)
                    drawArc(Color(0x40FFFFFF), 0f, 360f, false, topLeft, arc, style = Stroke(w))
                    drawArc(ring, -90f, 360f * progress, false, topLeft, arc, style = Stroke(w, cap = StrokeCap.Round))
                }
                Icon(icon, null, Modifier.size(24.dp), tint = Color.White)
            }
            Spacer(Modifier.height(8.dp))
            Text(label, fontSize = 11.sp, lineHeight = 14.sp, color = Color.White, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

/** "Added “Dune” to Watch later" from the provider's title. */
fun watchLaterNotice(name: String, saved: Boolean): String {
    val t = MetaTitle.parse(name).title
    return if (saved) "Added “$t” to Watch later" else "Removed “$t” from Watch later"
}

/** "✓ Watched" / "Continue" tag in a poster's corner. */
@Composable
fun WatchBadge(state: WatchState, modifier: Modifier = Modifier) {
    val (text, bg, fg) = when (state) {
        WatchState.WATCHED -> Triple("✓ Watched", Palette.Success, Color(0xFF052E16))
        WatchState.IN_PROGRESS -> Triple("Continue", Palette.PrimaryDeep, Color.White)
        WatchState.NONE -> return
    }
    Box(modifier.clip(RoundedCornerShape(5.dp)).background(bg.copy(alpha = 0.92f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

/**
 * Bounds-checked read of a paged list. The grid's item count can lag one frame behind the list
 * when it shrinks (e.g. removing the last favorite), and LazyPagingItems throws on a stale index.
 */
private fun <T : Any> LazyPagingItems<T>.at(index: Int): T? = if (index in 0 until itemCount) get(index) else null
