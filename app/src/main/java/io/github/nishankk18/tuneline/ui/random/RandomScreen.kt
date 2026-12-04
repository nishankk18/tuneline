package io.github.nishankk18.tuneline.ui.random

import io.github.nishankk18.tuneline.ui.vod.watchLaterNotice
import io.github.nishankk18.tuneline.data.db.ContentType
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.repo.RANDOM_GENRES
import io.github.nishankk18.tuneline.data.repo.RANDOM_LANGUAGES
import io.github.nishankk18.tuneline.data.repo.RandomPicks
import io.github.nishankk18.tuneline.ui.components.SectionTitle
import io.github.nishankk18.tuneline.ui.components.ToggleChip
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Route
import io.github.nishankk18.tuneline.ui.shell.Section
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import io.github.nishankk18.tuneline.ui.vod.PosterCard
import io.github.nishankk18.tuneline.ui.vod.PosterItem
import kotlinx.coroutines.launch

private const val CACHE_KEY = "random"

/**
 * Random picks: choose languages (remembered), Movies or Series, and a genre; get five titles
 * from your catalog; Shuffle for five more.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RandomScreen(vm: TvViewModel, nav: Navigator) {
    val c = LocalContext.current.container
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val p = playlist ?: return
    val favMovies by remember(p.id) { c.db.user().observeFavoriteKeys(p.id, ContentType.VOD) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val favSeries by remember(p.id) { c.db.user().observeFavoriteKeys(p.id, ContentType.SERIES) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val laterMovies by remember(p.id) { c.vod.watchLaterKeys(p.id, ContentType.VOD) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val laterSeries by remember(p.id) { c.vod.watchLaterKeys(p.id, ContentType.SERIES) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var series by rememberSaveable { mutableStateOf(false) }
    var genreLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var round by rememberSaveable { mutableIntStateOf(0) }
    var lastOpened by rememberSaveable { mutableStateOf<String?>(null) }
    val languages = settings.randomLanguages
    val skipWatched = settings.randomSkipWatched
    val genre = RANDOM_GENRES.firstOrNull { it.label == genreLabel && it.availableFor(series) }
    // The picks for exactly this choice and round live in the view model, so BACK from a title
    // shows the same five instead of drawing new ones.
    val cacheKey = "${p.id}|$series|${languages.sorted()}|${genre?.label}|$skipWatched|$round"
    @Suppress("UNCHECKED_CAST")
    fun cached() = (vm.screenCache[CACHE_KEY] as? Pair<String, RandomPicks.Result>)?.takeIf { it.first == cacheKey }?.second
    var result by remember { mutableStateOf(cached()) }
    var loading by remember { mutableStateOf(false) }

    val firstFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }

    BackHandler { nav.openSection(Section.TV) }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        if (lastOpened != null && runCatching { restoreFocus.requestFocus() }.isSuccess) lastOpened = null
        else runCatching { firstFocus.requestFocus() }
    }
    LaunchedEffect(cacheKey) {
        val g = genre ?: run { result = null; return@LaunchedEffect }
        cached()?.let { result = it; return@LaunchedEffect }
        loading = true
        try {
            val r = c.random.next(p, series, languages.toList(), g, skipWatched = skipWatched)
            result = r
            vm.screenCache[CACHE_KEY] = cacheKey to r
        } finally {
            loading = false
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = Safe.H, top = Safe.V, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Random", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.width(24.dp))
                Row(Modifier.focusRestorer(firstFocus).focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToggleChip("Movies", !series, Modifier.focusRequester(firstFocus)) { series = false; round = 0 }
                    ToggleChip("Series", series) { series = true; round = 0 }
                    Spacer(Modifier.width(12.dp))
                    // On by default: Random is for finding something new.
                    ToggleChip("Skip watched", skipWatched) {
                        scope.launch { c.settings.setRandomSkipWatched(!skipWatched); round = 0 }
                    }
                }
            }
        }
        item(key = "languages") {
            SectionTitle("Languages", Modifier.padding(top = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RANDOM_LANGUAGES.forEach { lang ->
                    val on = lang.code in languages
                    ToggleChip(lang.name, on) {
                        // Keep at least one language.
                        val next = if (on) languages - lang.code else languages + lang.code
                        if (next.isNotEmpty()) scope.launch { c.settings.setRandomLanguages(next); round = 0 }
                    }
                }
            }
        }
        item(key = "genres") {
            SectionTitle("Genre", Modifier.padding(top = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RANDOM_GENRES.filter { it.availableFor(series) }.forEach { g ->
                    ToggleChip(g.label, g.label == genre?.label) { genreLabel = g.label; round = 0 }
                }
            }
        }
        item(key = "picks") {
            Column(Modifier.padding(top = 18.dp)) {
                when {
                    genre == null -> Text("Pick a genre to get 5 suggestions", color = Palette.TextDim, style = MaterialTheme.typography.titleMedium)
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Spinner(size = 28.dp)
                        Spacer(Modifier.width(14.dp))
                        Text("Finding something good…", color = Palette.TextDim, style = MaterialTheme.typography.titleMedium)
                    }
                    else -> result?.let { r ->
                        if (r.picks.isNotEmpty()) {
                            SectionTitle("${genre.label} · ${if (series) "Series" else "Movies"}")
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)) {
                                r.picks.forEach { pick ->
                                    PosterCard(
                                        PosterItem(pick.key, pick.title, pick.poster, listOfNotNull(pick.year, pick.language.ifBlank { null }).joinToString(" · "), pick.rating),
                                        favorite = pick.vod?.let { it.id in favMovies } ?: pick.series?.let { it.id in favSeries } ?: false,
                                        watchLater = pick.vod?.let { it.id in laterMovies } ?: pick.series?.let { it.id in laterSeries } ?: false,
                                        onClick = {
                                            lastOpened = pick.key
                                            pick.vod?.let { nav.push(Route.VodDetails(it)) }
                                            pick.series?.let { nav.push(Route.SeriesDetails(it)) }
                                        },
                                        onLongClick = {
                                            scope.launch {
                                                pick.vod?.let { v ->
                                                    c.vod.cacheForFavorites(v)
                                                    vm.notify(watchLaterNotice(v.name, c.vod.toggleWatchLater(p.id, v.id, ContentType.VOD)))
                                                }
                                                pick.series?.let { sr ->
                                                    c.vod.cacheForFavorites(sr)
                                                    vm.notify(watchLaterNotice(sr.name, c.vod.toggleWatchLater(p.id, sr.id, ContentType.SERIES)))
                                                }
                                            }
                                        },
                                        modifier = Modifier.width(150.dp).then(if (pick.key == lastOpened) Modifier.focusRequester(restoreFocus) else Modifier),
                                    )
                                }
                            }
                        }
                        r.note?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(0.8f))
                        }
                        Spacer(Modifier.height(14.dp))
                        TvButton("Shuffle", { round++ }, icon = Icons.Default.Shuffle, primary = true)
                    }
                }
            }
        }
    }
}
