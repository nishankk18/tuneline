package io.github.nishankk18.tuneline.ui.vod

import io.github.nishankk18.tuneline.ui.components.initials
import io.github.nishankk18.tuneline.provider.CastMember
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import io.github.nishankk18.tuneline.data.meta.Artwork
import io.github.nishankk18.tuneline.data.meta.MetaTitle
import io.github.nishankk18.tuneline.data.repo.StatsTag
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.nishankk18.tuneline.AppContainer
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.meta.withOnline
import io.github.nishankk18.tuneline.data.meta.needsOnline
import io.github.nishankk18.tuneline.data.repo.watchState
import io.github.nishankk18.tuneline.data.repo.fraction
import io.github.nishankk18.tuneline.data.repo.WatchState
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.EpisodeEntity
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.ProgressEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.player.PlayKind
import io.github.nishankk18.tuneline.player.PlayRequest
import io.github.nishankk18.tuneline.provider.SeriesDetails
import io.github.nishankk18.tuneline.provider.VodDetails
import io.github.nishankk18.tuneline.ui.components.EmptyState
import io.github.nishankk18.tuneline.ui.components.ProgressLine
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.components.TvIconButton
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.components.formatDuration
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.PlaybackSession
import io.github.nishankk18.tuneline.ui.shell.ProgressTarget
import io.github.nishankk18.tuneline.ui.shell.Route
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.launch

/** "Show (2023) [ENG] - S01E02 - Chilly Apothecary" -> "Chilly Apothecary" (falls back to "Episode N"). */
fun episodeTitle(seriesName: String, ep: EpisodeEntity): String {
    var t = ep.title.trim()
    if (t.startsWith(seriesName, ignoreCase = true)) t = t.substring(seriesName.length)
    t = t.replace(Regex("(?i)^[\\s\\-–:|.]*(s\\d{1,2}\\s*e\\d{1,3})?[\\s\\-–:|.]*"), "")
    return t.ifBlank { "Episode ${ep.episode}" }
}

fun movieSession(c: AppContainer, p: PlaylistEntity, vod: VodEntity, startMs: Long): PlaybackSession {
    val client = c.providers.get(p)
    return PlaybackSession(
        request = PlayRequest(
            id = "vod:${vod.id}",
            kind = PlayKind.VOD,
            title = vod.name,
            subtitle = vod.year,
            startPositionMs = startMs,
            stats = StatsTag(p.id, ContentType.VOD, vod.id, MetaTitle.parse(vod.name).title),
            resolve = { client.resolveVod(vod) },
        ),
        progress = ProgressTarget(ContentType.VOD, vod.id, vod.name, vod.poster),
    )
}

fun episodeSession(c: AppContainer, p: PlaylistEntity, series: SeriesEntity, episodes: List<EpisodeEntity>, index: Int, startMs: Long): PlaybackSession {
    val client = c.providers.get(p)
    val ep = episodes[index]
    return PlaybackSession(
        request = PlayRequest(
            id = "ep:${series.id}/${ep.id}",
            kind = PlayKind.VOD,
            title = series.name,
            subtitle = "S${ep.season} E${ep.episode} · ${episodeTitle(series.name, ep)}",
            startPositionMs = startMs,
            stats = StatsTag(p.id, ContentType.SERIES, series.id, MetaTitle.parse(series.name).title),
            resolve = { client.resolveEpisode(series, ep) },
        ),
        progress = ProgressTarget(ContentType.SERIES, "${series.id}/${ep.id}", "${series.name} · S${ep.season}E${ep.episode}", ep.poster ?: series.poster),
        next = if (index + 1 < episodes.size) {
            { episodeSession(c, p, series, episodes, index + 1, 0) }
        } else null,
    )
}

/** Cast photos in circles with names under them, as many as fit on one line. */
@Composable
private fun CastRow(people: List<CastMember>, modifier: Modifier = Modifier, photo: Dp = 56.dp) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = 12.dp
        val itemWidth = photo + 16.dp
        val fit = ((maxWidth + gap) / (itemWidth + gap)).toInt().coerceAtLeast(1)
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            people.take(fit).forEach { CastFace(it, itemWidth, photo) }
        }
    }
}

@Composable
private fun CastFace(person: CastMember, width: Dp, photo: Dp) {
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(photo).clip(CircleShape).background(Palette.SurfaceHigh), contentAlignment = Alignment.Center) {
            var failed by remember(person.photo) { mutableStateOf(false) }
            if (person.photo != null && !failed) {
                // Headshots are portrait: keep the top of the picture, where the face is.
                AsyncImage(
                    person.photo, person.name,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    onError = { failed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(initials(person.name), style = MaterialTheme.typography.titleSmall, color = Palette.TextDim)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            person.name, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        person.character?.let {
            Text(
                it, fontSize = 10.sp, lineHeight = 12.sp, color = Palette.TextFaint, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FavoriteButton(on: Boolean, onClick: () -> Unit) = TvIconButton(
    if (on) Icons.Default.Star else Icons.Default.StarBorder,
    if (on) "In favorites" else "Add to favorites",
    onClick,
    tint = if (on) Palette.Warning else Color.Unspecified,
)

@Composable
private fun WatchLaterButton(on: Boolean, onClick: () -> Unit) = TvIconButton(
    if (on) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
    if (on) "In Watch later" else "Watch later",
    onClick,
)

@Composable
private fun Backdrop(url: String?) {
    Box(Modifier.fillMaxSize()) {
        if (!url.isNullOrBlank()) {
            AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Palette.Background, 0.55f to Palette.Background.copy(alpha = 0.92f), 1f to Palette.Background.copy(alpha = 0.55f))
            )
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Palette.Background)))
    }
}

@Composable
private fun PosterImage(url: String?, title: String, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Surface), contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank()) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.TextDim, modifier = Modifier.padding(16.dp), maxLines = 5)
        } else {
            AsyncImage(Artwork.poster(url), title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun MetaLine(details: VodDetails?, year: String?, rating: String?) {
    // A provider rating of 0 means "none"; an online one says where it came from.
    val providerRating = rating?.toDoubleOrNull()?.takeIf { it > 0 }
    val shown = details?.rating?.toDoubleOrNull()?.takeIf { it > 0 }
    val parts = listOfNotNull(
        details?.year ?: year,
        when {
            shown != null -> "★ %.1f".format(shown) + (details?.source?.let { " $it" } ?: "")
            providerRating != null -> "★ %.1f".format(providerRating)
            else -> null
        },
        details?.durationSec?.takeIf { it > 0 }?.let { "${it / 3600}h ${(it % 3600) / 60}m".removePrefix("0h ") },
        details?.genre,
    )
    if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), color = Palette.TextDim, style = MaterialTheme.typography.titleSmall)
}

@Composable
fun VodDetailsScreen(vod: VodEntity, vm: TvViewModel, nav: Navigator) {
    val c = LocalContext.current.container
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val p = playlist ?: return
    val scope = rememberCoroutineScope()
    var details by remember { mutableStateOf<VodDetails?>(null) }
    var progress by remember { mutableStateOf<ProgressEntity?>(null) }
    var favorite by remember { mutableStateOf(false) }
    var later by remember { mutableStateOf(false) }
    val playFocus = remember { FocusRequester() }

    BackHandler { nav.pop() }
    LaunchedEffect(vod.id) {
        c.vod.cacheForFavorites(vod) // so "Continue watching" can reopen paged (Stalker) items
        favorite = c.live.isFavorite(p.id, vod.id, ContentType.VOD)
        later = c.vod.isWatchLater(p.id, vod.id, ContentType.VOD)
        val fromProvider = c.vod.vodDetails(p, vod)
        details = fromProvider
        // Fill whatever the provider left out (plot, cast, rating, artwork) from TMDB.
        if (fromProvider.needsOnline()) c.meta.movie(vod.name)?.let { details = fromProvider.withOnline(it) }
    }
    // Reload progress each time we come back from the player.
    LaunchedEffect(nav.stack.size) {
        progress = c.vod.progressFor(p.id, ContentType.VOD, vod.id)
        // The primary button changes (Play -> Resume) with progress; focus it after it recomposes.
        repeat(3) { withFrameNanos { } }
        runCatching { playFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(details?.backdrop?.let(Artwork::backdrop) ?: Artwork.poster(details?.poster ?: vod.poster))
        Row(Modifier.fillMaxSize().padding(horizontal = Safe.H, vertical = Safe.V + 20.dp)) {
            PosterImage(details?.poster ?: vod.poster, vod.name, Modifier.width(230.dp).height(345.dp))
            Spacer(Modifier.width(36.dp))
            Column(Modifier.weight(1f)) {
                Text(vod.name, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaLine(details, vod.year, vod.rating)
                    if (progress?.watchState() == WatchState.WATCHED) {
                        Spacer(Modifier.width(14.dp))
                        WatchBadge(WatchState.WATCHED)
                    }
                }
                Spacer(Modifier.height(16.dp))
                val people = details?.people.orEmpty()
                Text(
                    details?.plot ?: vod.plot ?: "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextDim,
                    // Room for the cast row below, so the buttons stay on screen.
                    maxLines = if (people.isNotEmpty()) 4 else 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.85f),
                )
                details?.director?.let {
                    Spacer(Modifier.height(10.dp))
                    Text("Director: $it", color = Palette.TextFaint, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
                if (people.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    CastRow(people)
                } else {
                    details?.cast?.let {
                        Text("Cast: $it", color = Palette.TextFaint, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(if (people.isNotEmpty()) 18.dp else 24.dp))
                val prog = progress
                val canResume = prog != null && prog.positionMs > 30_000 && (prog.durationMs == 0L || prog.positionMs < prog.durationMs * 0.95)
                if (canResume && prog != null && prog.durationMs > 0) {
                    ProgressLine(prog.positionMs.toFloat() / prog.durationMs, Modifier.width(360.dp))
                    Spacer(Modifier.height(12.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (canResume && prog != null) {
                        TvButton("Resume ${formatDuration(prog.positionMs)}", { nav.push(Route.Player(movieSession(c, p, vod, prog.positionMs))) },
                            Modifier.focusRequester(playFocus), icon = Icons.Default.PlayArrow, primary = true)
                        TvButton("From start", { nav.push(Route.Player(movieSession(c, p, vod, 0))) }, icon = Icons.Default.Replay)
                    } else {
                        TvButton("Play", { nav.push(Route.Player(movieSession(c, p, vod, 0))) },
                            Modifier.focusRequester(playFocus), icon = Icons.Default.PlayArrow, primary = true)
                    }
                    FavoriteButton(favorite) {
                        scope.launch {
                            c.vod.cacheForFavorites(vod)
                            favorite = c.live.toggleFavorite(p.id, vod.id, ContentType.VOD)
                        }
                    }
                    WatchLaterButton(later) {
                        scope.launch {
                            c.vod.cacheForFavorites(vod)
                            later = c.vod.toggleWatchLater(p.id, vod.id, ContentType.VOD)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SeriesDetailsScreen(series: SeriesEntity, vm: TvViewModel, nav: Navigator) {
    val c = LocalContext.current.container
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val p = playlist ?: return
    val scope = rememberCoroutineScope()
    var details by remember { mutableStateOf<SeriesDetails?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var season by remember { mutableStateOf<Int?>(null) }
    var favorite by remember { mutableStateOf(false) }
    var later by remember { mutableStateOf(false) }
    val progress by remember(p.id) { c.vod.progress(p.id, ContentType.SERIES) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val progressMap = remember(progress) { progress.associateBy { it.itemKey } }
    val firstEpisode = remember { FocusRequester() }
    val seasonFocus = remember { FocusRequester() }

    BackHandler { nav.pop() }
    LaunchedEffect(series.id) {
        c.vod.cacheForFavorites(series)
        favorite = c.live.isFavorite(p.id, series.id, ContentType.SERIES)
        later = c.vod.isWatchLater(p.id, series.id, ContentType.SERIES)
        suspend fun pickSeason(d: SeriesDetails) {
            if (season != null && d.episodes.any { it.season == season }) return
            // Open on the season of the most recently watched episode.
            val last = c.vod.lastWatchedEpisode(p.id, series.id, d.episodes)
            season = last?.season ?: d.episodes.firstOrNull()?.season
        }
        // Instant from cache, then refreshed from the provider.
        c.vod.cachedSeriesDetails(p, series)?.let { details = it; pickSeason(it) }
        try {
            val d = c.vod.seriesDetails(p, series)
            details = d
            pickSeason(d)
        } catch (e: Exception) {
            if (details == null) error = e.message ?: "Couldn't load episodes"
        }
        // Fill gaps in the show's info from TMDB / TVmaze.
        val info = details?.info
        if (info.needsOnline()) {
            c.meta.series(series.name)?.let { online -> details?.let { d -> details = d.copy(info = info.withOnline(online) ?: d.info) } }
        }
    }

    val episodes = details?.episodes.orEmpty()
    val seasons = episodes.map { it.season }.distinct().sorted()
    val seasonEpisodes = episodes.filter { it.season == season }

    val focusEpisodeId = remember(seasonEpisodes, progressMap) {
        seasonEpisodes.maxByOrNull { progressMap["${series.id}/${it.id}"]?.updatedAt ?: 0L }
            ?.takeIf { progressMap.containsKey("${series.id}/${it.id}") }?.id ?: seasonEpisodes.firstOrNull()?.id
    }
    val episodeListState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(details != null, season) {
        if (details == null) return@LaunchedEffect
        val idx = seasonEpisodes.indexOfFirst { it.id == focusEpisodeId }.coerceAtLeast(0)
        episodeListState.scrollToItem((idx - 2).coerceAtLeast(0))
        repeat(3) { withFrameNanos { } }
        runCatching { firstEpisode.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(details?.info?.backdrop?.let(Artwork::backdrop) ?: Artwork.poster(details?.info?.poster ?: series.poster))
        Row(Modifier.fillMaxSize().padding(horizontal = Safe.H, vertical = Safe.V)) {
            Column(Modifier.width(380.dp).fillMaxHeight()) {
                // The poster sits beside the title, which leaves room for the cast under the description.
                Row {
                    PosterImage(details?.info?.poster ?: series.poster, series.name, Modifier.width(120.dp).height(180.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(series.name, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                        MetaLine(details?.info, series.year, series.rating)
                    }
                }
                Spacer(Modifier.height(14.dp))
                val people = details?.info?.people.orEmpty()
                val cast = details?.info?.cast
                Text(
                    details?.info?.plot ?: series.plot ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.TextDim,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                if (people.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    CastRow(people, photo = 48.dp)
                } else {
                    cast?.let {
                        Spacer(Modifier.height(6.dp))
                        Text("Cast: $it", color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FavoriteButton(favorite) {
                        scope.launch {
                            c.vod.cacheForFavorites(series)
                            favorite = c.live.toggleFavorite(p.id, series.id, ContentType.SERIES)
                        }
                    }
                    WatchLaterButton(later) {
                        scope.launch {
                            c.vod.cacheForFavorites(series)
                            later = c.vod.toggleWatchLater(p.id, series.id, ContentType.SERIES)
                        }
                    }
                }
            }
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                when {
                    error != null -> EmptyState("Couldn't load episodes", error)
                    details == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
                    episodes.isEmpty() -> EmptyState("No episodes", "The provider returned no episodes for this series.")
                    else -> {
                        if (seasons.size > 1) {
                            LazyRow(
                                Modifier.focusRestorer(seasonFocus),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                            ) {
                                items(seasons) { s ->
                                    TvSurface(
                                        onClick = { season = s },
                                        selected = s == season,
                                        container = Palette.Surface,
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = if (s == season) Modifier.focusRequester(seasonFocus) else Modifier,
                                    ) {
                                        Text(
                                            "Season $s",
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (s == season) Palette.Primary else Palette.Text,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        LazyColumn(Modifier.fillMaxSize().focusRestorer(firstEpisode), state = episodeListState, contentPadding = PaddingValues(bottom = 24.dp)) {
                            items(seasonEpisodes, key = { it.id }) { ep ->
                                val idx = episodes.indexOf(ep)
                                val pr = progressMap["${series.id}/${ep.id}"]
                                TvSurface(
                                    onClick = {
                                        val resume = pr?.takeIf { it.positionMs > 30_000 && (it.durationMs == 0L || it.positionMs < it.durationMs * 0.95) }?.positionMs ?: 0
                                        nav.push(Route.Player(episodeSession(c, p, series, episodes, idx, resume)))
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                        .then(if (ep.id == focusEpisodeId) Modifier.focusRequester(firstEpisode) else Modifier),
                                    container = Palette.Surface.copy(alpha = 0.4f),
                                ) {
                                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${ep.episode}", style = MaterialTheme.typography.titleLarge, color = Palette.Primary, modifier = Modifier.width(48.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(episodeTitle(series.name, ep), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            ep.plot?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                                            if (pr != null && pr.watchState() == WatchState.IN_PROGRESS && pr.durationMs > 0) {
                                                Spacer(Modifier.height(6.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    ProgressLine(pr.fraction(), Modifier.width(240.dp))
                                                    Spacer(Modifier.width(10.dp))
                                                    Text("${((pr.durationMs - pr.positionMs) / 60_000).coerceAtLeast(1)} min left", color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall)
                                                }
                                            }
                                        }
                                        if (pr?.watchState() == WatchState.WATCHED) {
                                            WatchBadge(WatchState.WATCHED)
                                            Spacer(Modifier.width(12.dp))
                                        }
                                        if (ep.durationSec > 0) Text("${ep.durationSec / 60} min", color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall)
                                        Spacer(Modifier.size(4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
