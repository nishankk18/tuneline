@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package io.github.nishankk18.tuneline.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.withFrameNanos
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.ui.components.PinDialog
import io.github.nishankk18.tuneline.ui.components.DialogOption
import io.github.nishankk18.tuneline.ui.components.OptionsDialog
import io.github.nishankk18.tuneline.ui.components.Toast
import io.github.nishankk18.tuneline.ui.guide.GuidePreviewHeight
import io.github.nishankk18.tuneline.ui.guide.GuidePreviewWidth
import io.github.nishankk18.tuneline.ui.guide.GuideScreen
import io.github.nishankk18.tuneline.ui.live.LiveScreen
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.search.SearchScreen
import io.github.nishankk18.tuneline.ui.settings.PlaylistEditScreen
import io.github.nishankk18.tuneline.ui.settings.SettingsScreen
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import io.github.nishankk18.tuneline.ui.vod.PlayerScreen
import io.github.nishankk18.tuneline.ui.vod.SeriesDetailsScreen
import io.github.nishankk18.tuneline.ui.vod.VodBrowserScreen
import io.github.nishankk18.tuneline.ui.vod.VodDetailsScreen
import kotlinx.coroutines.delay

private enum class VideoMode { FULL, WINDOW, HIDDEN }

/**
 * Root of the UI: the video surface at the bottom, the current screen above it, and global
 * dialogs (PIN) on top. The video node never moves in the tree, so switching between Live TV and
 * the guide's preview window only resizes it instead of restarting playback.
 */
@Composable
fun AppShell(vm: TvViewModel, onExit: () -> Unit) {
    val c = LocalContext.current.container
    val nav = vm.nav
    val route = nav.current
    // One value for "loaded" and "empty": deciding from two separate flows raced on a slow cold
    // start and showed the welcome screen even though playlists were saved.
    val saved by vm.savedPlaylists.collectAsStateWithLifecycle()
    val pendingPin by vm.pendingPin.collectAsStateWithLifecycle()
    // The global PIN pad takes focus from whatever row opened it; give it back afterwards (focus
    // otherwise fell to the side rail). This effect sits above the pad in composition, so it runs
    // before the pad's own focus request and can still see the focused row.
    val screenFocus = remember { FocusRequester() }
    var savedForPin by remember { mutableStateOf(false) }
    val pickerOpen by vm.playlistPicker.collectAsStateWithLifecycle()
    val activePlaylist by vm.playlist.collectAsStateWithLifecycle()
    LaunchedEffect(pendingPin != null || pickerOpen) {
        if (pendingPin != null || pickerOpen) {
            savedForPin = runCatching { screenFocus.saveFocusedChild() }.getOrDefault(false)
        } else if (savedForPin) {
            savedForPin = false
            withFrameNanos { }
            runCatching { screenFocus.restoreFocusedChild() }
        }
    }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeCount by remember { mutableIntStateOf(0) }
    var noticeMs by remember { mutableLongStateOf(5_000L) }
    LaunchedEffect(vm) { vm.messages.collect { notice = it.text; noticeMs = it.durationMs; noticeCount++ } }
    LaunchedEffect(noticeCount) { if (notice != null) { delay(noticeMs); notice = null } }

    // Each back-stack entry keeps its saveable state (search text, chosen category, scroll
    // position) while a details page or the player is on top of it; it is dropped when popped.
    val stateHolder = rememberSaveableStateHolder()
    val entryKeys = nav.stack.mapIndexed { i, r -> entryKey(i, r) }
    val knownKeys = remember { mutableSetOf<String>() }
    LaunchedEffect(entryKeys) {
        (knownKeys - entryKeys.toSet()).forEach { stateHolder.removeState(it) }
        knownKeys.clear()
        knownKeys += entryKeys
    }

    // First run (or the last playlist was deleted): go straight to "add playlist".
    LaunchedEffect(saved?.isEmpty()) {
        if (saved?.isEmpty() == true && route !is Route.PlaylistEdit) nav.push(Route.PlaylistEdit(null, firstRun = true))
    }

    val mode = when (route) {
        Route.Live, is Route.Player -> VideoMode.FULL
        Route.Guide -> VideoMode.WINDOW
        else -> VideoMode.HIDDEN
    }
    // Screens without video release the stream (many accounts allow a single connection).
    LaunchedEffect(mode) { if (mode == VideoMode.HIDDEN) c.player.stop() }

    Box(Modifier.fillMaxSize().background(Palette.Background)) {
        if (mode != VideoMode.HIDDEN) {
            VideoLayer(
                c.player,
                if (mode == VideoMode.FULL) Modifier.fillMaxSize()
                else Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = Safe.V, end = Safe.H)
                    .size(GuidePreviewWidth, GuidePreviewHeight)
                    .clip(RoundedCornerShape(12.dp)),
            )
        }

        Box(Modifier.fillMaxSize().focusRequester(screenFocus).focusGroup()) {
        stateHolder.SaveableStateProvider(entryKeys.last()) {
        when (route) {
            Route.Live -> LiveScreen(vm, c.player, nav, onExit)
            Route.Guide -> Browse(Section.GUIDE, vm, nav) { GuideScreen(vm, c.player, nav) }
            Route.Movies -> Browse(Section.MOVIES, vm, nav) { VodBrowserScreen(ContentType.VOD, vm, nav) }
            Route.Series -> Browse(Section.SERIES, vm, nav) { VodBrowserScreen(ContentType.SERIES, vm, nav) }
            Route.Search -> Browse(Section.SEARCH, vm, nav) { SearchScreen(vm, nav) }
            Route.Random -> Browse(Section.RANDOM, vm, nav) { io.github.nishankk18.tuneline.ui.random.RandomScreen(vm, nav) }
            is Route.MultiView -> io.github.nishankk18.tuneline.ui.multiview.MultiViewScreen(vm, nav, route.withChannel)
            Route.Settings -> Browse(Section.SETTINGS, vm, nav) { SettingsScreen(vm, nav) }
            is Route.PlaylistEdit -> PlaylistEditScreen(route.playlistId, route.firstRun, nav)
            is Route.VodDetails -> VodDetailsScreen(route.vod, vm, nav)
            is Route.SeriesDetails -> SeriesDetailsScreen(route.series, vm, nav)
            is Route.Player -> PlayerScreen(route.session, vm, nav)
        }
        }
        }

        Toast(notice, Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp))

        if (pickerOpen) {
            OptionsDialog(
                "Switch playlist",
                saved.orEmpty().map { pl ->
                    DialogOption(pl.name, subtitle = io.github.nishankk18.tuneline.ui.settings.playlistKind(pl), selected = pl.id == activePlaylist?.id) {
                        vm.playlistPicker.value = false
                        if (pl.id != activePlaylist?.id) {
                            vm.switchPlaylist(pl.id)
                            nav.openSection(Section.TV)
                        }
                    }
                },
                onDismiss = { vm.playlistPicker.value = false },
            )
        }

        pendingPin?.let {
            PinDialog(
                title = "Enter PIN",
                subtitle = "This content is locked",
                onDismiss = { vm.pendingPin.value = null },
            ) { pin -> vm.submitPin(pin) }
        }
    }
}

/** Browse sections get the collapsed side rail on the left; it expands over the content on focus. */
@Composable
private fun Browse(section: Section, vm: TvViewModel, nav: Navigator, content: @Composable BoxScope.() -> Unit) {
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(start = RailCollapsedWidth), content = content)
        SideMenu(
            current = section,
            onSelect = { nav.openSection(it) },
            playlistName = playlist?.name,
            refresh = rememberRefreshState(vm),
            onSwitchPlaylist = if (playlists.size > 1) { { vm.playlistPicker.value = true } } else null,
        )
    }
}

private fun entryKey(index: Int, r: Route): String = "$index:" + when (r) {
    is Route.VodDetails -> "vod:${r.vod.id}"
    is Route.SeriesDetails -> "series:${r.series.id}"
    is Route.Player -> "player:${r.session.request.id}"
    is Route.PlaylistEdit -> "edit:${r.playlistId}:${r.firstRun}"
    is Route.MultiView -> "multiview"
    else -> r.toString()
}
