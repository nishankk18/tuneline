package io.github.nishankk18.tuneline.ui.settings

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LiveTv
import io.github.nishankk18.tuneline.provider.m3u.FreeTv
import io.github.nishankk18.tuneline.data.repo.Language
import io.github.nishankk18.tuneline.data.repo.RANDOM_LANGUAGES
import io.github.nishankk18.tuneline.player.AspectMode
import io.github.nishankk18.tuneline.player.VideoQuality
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.theme.Themes
import io.github.nishankk18.tuneline.ui.theme.AppTheme
import androidx.compose.material.icons.filled.Palette
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.BuildConfig
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.CategoryWithFlags
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.data.prefs.DecoderMode
import io.github.nishankk18.tuneline.data.sync.SyncStatus
import io.github.nishankk18.tuneline.ui.components.DialogOption
import io.github.nishankk18.tuneline.ui.components.MenuRow
import io.github.nishankk18.tuneline.ui.components.ConfirmDialog
import io.github.nishankk18.tuneline.ui.components.OptionsDialog
import io.github.nishankk18.tuneline.ui.components.TextInputDialog
import io.github.nishankk18.tuneline.ui.components.PinDialog
import io.github.nishankk18.tuneline.ui.components.SectionTitle
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Route
import io.github.nishankk18.tuneline.ui.shell.Section
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class Pane(val title: String) {
    PLAYLISTS("Playlists"), ACCOUNT("Account"), STATS("Watch stats"), APPEARANCE("Appearance"), PLAYER("Player"), GUIDE("TV Guide"),
    INFO("Movie info"), PARENTAL("Parental control"), SPEED("Speed test"), REMOTE("Remote control"), DEVICE("Device info"), ABOUT("About"),
}

private val PLAYER_LANGUAGES = RANDOM_LANGUAGES + listOf(Language("ur", "Urdu"), Language("ar", "Arabic"))
private fun langName(code: String) = PLAYER_LANGUAGES.firstOrNull { it.code == code }?.name ?: code
private val SUB_SIZES = listOf(0.75f to "Small", 1f to "Normal", 1.25f to "Large", 1.5f to "Extra large")
private fun shiftLabel(minutes: Int): String = if (minutes == 0) "No shift" else
    (if (minutes > 0) "+" else "−") + "${kotlin.math.abs(minutes) / 60}:" + "%02d".format(kotlin.math.abs(minutes) % 60)

private sealed interface Dialog {
    data class PlaylistActions(val p: PlaylistEntity) : Dialog
    data class DeletePlaylist(val p: PlaylistEntity) : Dialog
    data object Decoder : Dialog
    data object Buffer : Dialog
    data object FutureDays : Dialog
    data object PastDays : Dialog
    data object NewPin : Dialog
    data object ConfirmPin : Dialog
    data object VerifyForChange : Dialog
    data object VerifyForRemove : Dialog
    data object TmdbKey : Dialog
    data object ResetStats : Dialog
    /** [p] null = adding Free TV. */
    data class FreeTvLangs(val p: PlaylistEntity?) : Dialog
    data object Aspect : Dialog
    data object Quality : Dialog
    data object AudioLang : Dialog
    data object SubLang : Dialog
    data object SubSize : Dialog
    data object StreamFormat : Dialog
    data object EpgShift : Dialog
    data object ResetSoftware : Dialog
    data class Category(val item: CategoryWithFlags) : Dialog
}

@Composable
fun SettingsScreen(vm: TvViewModel, nav: Navigator) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val active by vm.playlist.collectAsStateWithLifecycle()
    val sync by c.sync.status.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val channelCount = vm.allChannels.collectAsStateWithLifecycle().value.size
    var pane by rememberSaveable { mutableStateOf(Pane.PLAYLISTS) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var statsVersion by remember { mutableIntStateOf(0) }
    var newPin by remember { mutableStateOf("") }
    val firstPane = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    var hadDialog by remember { mutableStateOf(false) }

    BackHandler { nav.openSection(Section.TV) }
    LaunchedEffect(Unit) { runCatching { firstPane.requestFocus() } }
    LaunchedEffect(dialog) {
        if (dialog != null) hadDialog = true
        else if (hadDialog) {
            hadDialog = false
            // Wait for the dialog to leave composition, otherwise focus falls back to the menu.
            repeat(2) { withFrameNanos { } }
            runCatching { contentFocus.requestFocus() }
        }
    }

    Row(Modifier.fillMaxSize().padding(top = Safe.V, end = Safe.H)) {
        Column(
            Modifier
                .width(280.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                // LEFT from a page returns to that page's menu item (restorer + group), not to
                // whichever item happens to be level with the row (which switched pages).
                .focusRestorer(firstPane)
                .focusGroup()
                .onKeyEvent {
                    // RIGHT always lands on the top of the pane, not whatever row happens to be level with the menu item.
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight) {
                        runCatching { contentFocus.requestFocus() }.isSuccess
                    } else false
                },
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
            Pane.entries.forEach { p ->
                MenuRow(
                    title = p.title,
                    icon = when (p) {
                        Pane.PLAYLISTS -> Icons.Default.PlaylistPlay
                        Pane.ACCOUNT -> Icons.Default.AccountCircle
                        Pane.STATS -> Icons.Default.Insights
                        Pane.SPEED -> Icons.Default.Speed
                        Pane.REMOTE -> Icons.Default.SettingsRemote
                        Pane.APPEARANCE -> Icons.Default.Palette
                        Pane.DEVICE -> Icons.Default.Router
                        Pane.PLAYER -> Icons.Default.Tune
                        Pane.INFO -> Icons.Default.Movie
                        Pane.GUIDE -> Icons.AutoMirrored.Filled.ViewList
                        Pane.PARENTAL -> Icons.Default.Lock
                        Pane.ABOUT -> Icons.Default.Info
                    },
                    selected = pane == p,
                    onClick = { pane = p },
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .onFocusChanged { if (it.isFocused) pane = p }
                        .then(if (p == pane) Modifier.focusRequester(firstPane) else Modifier),
                )
            }
        }
        // Up/Down at the ends of a page stay put; only Left goes back to the menu. Otherwise ▲ on the
        // first row jumped into the menu and silently switched pages. The trap sits on a wrapper:
        // the list's own focusRestorer() sets onExit on the list and would override it there.
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange()
                    }
                }
                .focusGroup(),
        ) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .focusRequester(contentFocus)
                .focusRestorer(),
            contentPadding = PaddingValues(start = 24.dp, bottom = 40.dp, top = 52.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            when (pane) {
                Pane.PLAYLISTS -> {
                    items(playlists, key = { it.id }) { p ->
                        val st = sync[p.id]
                        MenuRow(
                            title = p.name,
                            subtitle = listOfNotNull(
                                playlistKind(p),
                                p.expiresText?.let { "Expires $it" },
                                when (st) {
                                    is SyncStatus.Running -> st.stage
                                    is SyncStatus.Failed -> "Last update failed: ${st.message}"
                                    else -> p.lastCatalogSync.takeIf { it > 0 }?.let { "Updated ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))}" }
                                },
                            ).joinToString(" · "),
                            trailing = if (p.id == active?.id) "Active" else null,
                            selected = p.id == active?.id,
                            onClick = { dialog = Dialog.PlaylistActions(p) },
                        )
                    }
                    item {
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton("Add playlist", { nav.push(Route.PlaylistEdit(null)) }, icon = Icons.Default.Add, primary = true)
                            if (playlists.none { FreeTv.isFreeTv(it) }) {
                                TvButton("Add Free TV", { dialog = Dialog.FreeTvLangs(null) }, icon = Icons.Default.LiveTv)
                            }
                        }
                    }
                }
                Pane.ACCOUNT -> item { AccountPanel(active) }
                Pane.STATS -> item { StatsPanel(statsVersion) { dialog = Dialog.ResetStats } }
                Pane.SPEED -> item { SpeedTestPanel(active) }
                Pane.REMOTE -> remoteGuideItems()
                Pane.APPEARANCE -> {
                    item {
                        Text(
                            "Color theme for the whole app. It changes as soon as you pick one.",
                            color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                        )
                    }
                    items(Themes.all, key = { it.id }) { t ->
                        ThemeRow(t, selected = t.id == settings.themeId) { scope.launch { c.settings.setTheme(t.id) } }
                    }
                }
                Pane.DEVICE -> {
                    item {
                        // The active STB playlist's MAC if there is one (it may be a provider-assigned
                        // MAC), otherwise the MAC this TV will offer when an STB portal is added.
                        val portalMac = active?.takeIf { it.type == PlaylistType.STALKER }?.mac
                        val deviceMac by produceState<String?>(initialValue = portalMac, portalMac) { if (portalMac == null) value = c.settings.deviceMac() }
                        deviceMac?.let { DeviceInfoCard(it, Modifier.width(620.dp)) }
                    }
                }
                Pane.PLAYER -> {
                    item {
                        val q = VideoQuality.entries.firstOrNull { it.name == settings.videoQuality } ?: VideoQuality.BEST
                        MenuRow(
                            "Video quality",
                            subtitle = "For streams that come in several qualities, up to 4K",
                            trailing = q.short,
                            onClick = { dialog = Dialog.Quality },
                        )
                    }
                    item {
                        MenuRow(
                            "Match frame rate",
                            subtitle = if (settings.matchFrameRate) "The TV switches to 24 Hz for films and 50 Hz for 25/50 fps channels. It may go black for a second when it switches"
                            else "Off: everything plays at the TV's usual refresh rate. Turn on for smoother films and Indian/UK channels",
                            trailing = if (settings.matchFrameRate) "On" else "Off",
                            onClick = { scope.launch { c.settings.setMatchFrameRate(!settings.matchFrameRate) } },
                        )
                    }
                    item {
                        MenuRow(
                            "Video size",
                            subtitle = "How the picture fills the screen",
                            trailing = AspectMode.entries.firstOrNull { it.name == settings.defaultAspect }?.label ?: "Fit",
                            onClick = { dialog = Dialog.Aspect },
                        )
                    }
                    item {
                        MenuRow("Audio language", trailing = settings.audioLanguage.ifBlank { null }?.let(::langName) ?: "Stream default", onClick = { dialog = Dialog.AudioLang })
                    }
                    item {
                        MenuRow(
                            "Subtitles",
                            trailing = when (settings.subtitleLanguage) { "" -> "Stream default"; "off" -> "Off"; else -> langName(settings.subtitleLanguage) },
                            onClick = { dialog = Dialog.SubLang },
                        )
                    }
                    item {
                        MenuRow("Subtitle size", trailing = SUB_SIZES.firstOrNull { it.first == settings.subtitleScale }?.second ?: "Normal", onClick = { dialog = Dialog.SubSize })
                    }
                    active?.takeIf { it.type == PlaylistType.XTREAM }?.let { a ->
                        item {
                            MenuRow(
                                "Live stream format",
                                subtitle = "Try HLS if live channels stutter or won't start",
                                trailing = if (a.liveFormat == "m3u8") "HLS" else "MPEG-TS",
                                onClick = { dialog = Dialog.StreamFormat },
                            )
                        }
                    }
                    item {
                        MenuRow("Decoder", subtitle = decoderLabel(settings.decoderMode), onClick = { dialog = Dialog.Decoder })
                    }
                    item {
                        MenuRow(
                            "Channels on the software decoder",
                            subtitle = if (settings.softwareVideoChannels.isEmpty()) "None. Set per channel: long-press OK on Live TV → Video decoder"
                            else "OK switches them all back to the hardware decoder",
                            trailing = "${settings.softwareVideoChannels.size}",
                            onClick = { if (settings.softwareVideoChannels.isNotEmpty()) dialog = Dialog.ResetSoftware },
                        )
                    }
                    item { MenuRow("Buffer before playing", trailing = "${settings.minBufferSec} s", onClick = { dialog = Dialog.Buffer }) }
                    item {
                        MenuRow(
                            "Channel up/down direction",
                            subtitle = if (settings.invertZap) "Up goes to the next channel" else "Down goes to the next channel",
                            onClick = { scope.launch { c.settings.setInvertZap(!settings.invertZap) } },
                        )
                    }
                    item { Toggle("Show channel numbers", settings.showChannelNumbers) { scope.launch { c.settings.setShowChannelNumbers(it) } } }
                    item { Toggle("Play last channel on start", settings.autoplayOnStart) { scope.launch { c.settings.setAutoplay(it) } } }
                }
                Pane.INFO -> {
                    item {
                        Toggle("Fill missing info from the internet", settings.onlineInfo) { scope.launch { c.settings.setOnlineInfo(it); c.meta.clear() } }
                    }
                    item {
                        MenuRow(
                            "TMDB API key",
                            subtitle = if (settings.tmdbKey.isNullOrBlank()) "Not set: series info still comes from TVmaze (no key needed)"
                            else "Set: movies and series use TMDB",
                            onClick = { dialog = Dialog.TmdbKey },
                        )
                    }
                    item {
                        Text(
                            "When your provider leaves out a plot, cast, rating or artwork, it's looked up online. " +
                                "Series work out of the box (TVmaze). For movies, add a free TMDB key: sign up at themoviedb.org, " +
                                "then Settings → API → create a Developer key, and paste the \"API Key\" or \"API Read Access Token\" here " +
                                "(the Google TV app on your phone makes typing easier).\n\n" +
                                "This product uses the TMDB API but is not endorsed or certified by TMDB. Series data also from TVmaze.",
                            color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp).width(620.dp),
                        )
                    }
                }
                Pane.GUIDE -> {
                    val st = active?.let { sync[it.id] }
                    item {
                        MenuRow(
                            "Update playlist & guide now",
                            subtitle = when (st) {
                                is SyncStatus.Running -> st.stage
                                is SyncStatus.Failed -> "Failed: ${st.message}"
                                else -> active?.lastEpgSync?.takeIf { it > 0 }?.let {
                                    "Guide updated ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))}"
                                } ?: "Never updated"
                            },
                            onClick = { active?.let { c.sync.refresh(it.id) } },
                        )
                    }
                    item { MenuRow("Update guide only", onClick = { active?.let { c.sync.refresh(it.id, catalog = false, epg = true) } }) }
                    active?.let { a ->
                        item {
                            MenuRow(
                                "Guide time shift",
                                subtitle = "Move every programme time if the guide is off by some hours",
                                trailing = shiftLabel(a.epgShiftMinutes),
                                onClick = { dialog = Dialog.EpgShift },
                            )
                        }
                    }
                    item { MenuRow("Days of guide to load ahead", trailing = "${settings.epgFutureDays}", onClick = { dialog = Dialog.FutureDays }) }
                    item { MenuRow("Days of guide to keep (catch-up)", trailing = "${settings.epgPastDays}", onClick = { dialog = Dialog.PastDays }) }
                    item {
                        Text(
                            "A custom XMLTV guide address can be set per playlist (Playlists → Edit → Advanced).",
                            color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                Pane.PARENTAL -> parentalItems(this, settings.hasPin, unlocked, active, vm, onDialog = { dialog = it }, onLockNow = { c.parental.lock() })
                Pane.ABOUT -> {
                    item { MenuRow("Version", trailing = BuildConfig.VERSION_NAME, onClick = {}) }
                    active?.let { p ->
                        item { MenuRow("Active playlist", subtitle = "${p.name} · ${typeName(p.type)}", onClick = {}) }
                        p.expiresText?.let { item { MenuRow("Subscription expires", trailing = it, onClick = {}) } }
                        item { MenuRow("Channels", trailing = channelCount.toString(), onClick = {}) }
                    }
                    item {
                        Text(
                            "Personal IPTV player. Streams and guide data come from your own provider.",
                            color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
        }
    }

    when (val d = dialog) {
        is Dialog.PlaylistActions -> OptionsDialog(
            d.p.name,
            buildList {
                if (d.p.id != active?.id) add(DialogOption("Switch to this playlist") { dialog = null; vm.switchPlaylist(d.p.id); nav.openSection(Section.TV) })
                add(DialogOption("Update now") { dialog = null; c.sync.refresh(d.p.id) })
                if (FreeTv.isFreeTv(d.p)) add(DialogOption("Languages…", FreeTv.languages(d.p.url).joinToString(", ") { it.name }) { dialog = Dialog.FreeTvLangs(d.p) })
                else add(DialogOption("Edit") { dialog = null; nav.push(Route.PlaylistEdit(d.p.id)) })
                add(DialogOption("Log out & remove") { dialog = Dialog.DeletePlaylist(d.p) })
            },
            onDismiss = { dialog = null },
        )
        Dialog.ResetSoftware -> ConfirmDialog(
            title = "Use the hardware decoder everywhere?",
            message = "${settings.softwareVideoChannels.size} channel(s) currently use the software decoder. They'll go back to the TV's hardware decoder.",
            confirm = "Switch back",
            onConfirm = {
                dialog = null
                scope.launch { c.settings.clearSoftwareVideo() }
            },
            onDismiss = { dialog = null },
        )
        Dialog.Quality -> OptionsDialog(
            "Video quality",
            VideoQuality.entries.map { q ->
                DialogOption(q.label, subtitle = q.hint, selected = settings.videoQuality == q.name) {
                    dialog = null
                    scope.launch { c.settings.setVideoQuality(q.name) }
                }
            },
            onDismiss = { dialog = null },
            subtitle = "Most provider channels and movies come in one quality and always play as sent. To pick one for a single video, use the player's Quality button.",
        )
        Dialog.Aspect -> OptionsDialog(
            "Video size",
            AspectMode.entries.map { m ->
                DialogOption(m.label, subtitle = m.hint, selected = settings.defaultAspect == m.name) {
                    dialog = null
                    scope.launch { c.settings.setDefaultAspect(m.name) }
                }
            },
            onDismiss = { dialog = null },
            subtitle = "Default for everything you play; change it for one video from the player's menu.",
        )
        Dialog.AudioLang -> OptionsDialog(
            "Audio language",
            listOf(DialogOption("Stream default", subtitle = "Whatever the channel or movie plays first", selected = settings.audioLanguage.isBlank()) {
                dialog = null; scope.launch { c.settings.setAudioLanguage("") }
            }) + PLAYER_LANGUAGES.map { l ->
                DialogOption(l.name, selected = settings.audioLanguage == l.code) { dialog = null; scope.launch { c.settings.setAudioLanguage(l.code) } }
            },
            onDismiss = { dialog = null },
            subtitle = "Used when a stream has this language; otherwise the stream's own default plays.",
        )
        Dialog.SubLang -> OptionsDialog(
            "Subtitles",
            listOf(
                DialogOption("Stream default", subtitle = "Only when the stream turns them on", selected = settings.subtitleLanguage.isBlank()) {
                    dialog = null; scope.launch { c.settings.setSubtitleLanguage("") }
                },
                DialogOption("Off", selected = settings.subtitleLanguage == "off") { dialog = null; scope.launch { c.settings.setSubtitleLanguage("off") } },
            ) + PLAYER_LANGUAGES.map { l ->
                DialogOption(l.name, selected = settings.subtitleLanguage == l.code) { dialog = null; scope.launch { c.settings.setSubtitleLanguage(l.code) } }
            },
            onDismiss = { dialog = null },
        )
        Dialog.SubSize -> OptionsDialog(
            "Subtitle size",
            SUB_SIZES.map { (scale, label) ->
                DialogOption(label, selected = settings.subtitleScale == scale) { dialog = null; scope.launch { c.settings.setSubtitleScale(scale) } }
            },
            onDismiss = { dialog = null },
        )
        Dialog.StreamFormat -> active?.let { a ->
            OptionsDialog(
                "Live stream format",
                listOf("ts" to ("MPEG-TS" to "Default; starts fastest"), "m3u8" to ("HLS" to "Can be steadier on weak connections")).map { (v, l) ->
                    DialogOption(l.first, subtitle = l.second, selected = a.liveFormat == v) {
                        dialog = null
                        scope.launch { c.playlists.update(a.copy(liveFormat = v)) }
                    }
                },
                onDismiss = { dialog = null },
            )
        }
        Dialog.EpgShift -> active?.let { a ->
            OptionsDialog(
                "Guide time shift",
                (-24..24).map { half ->
                    val m = half * 30
                    DialogOption(shiftLabel(m), selected = a.epgShiftMinutes == m) {
                        dialog = null
                        scope.launch {
                            c.playlists.update(a.copy(epgShiftMinutes = m))
                            c.sync.refresh(a.id, catalog = false, epg = true)
                        }
                    }
                },
                onDismiss = { dialog = null },
                subtitle = "The guide reloads with the new times.",
            )
        }
        is Dialog.FreeTvLangs -> FreeTvDialog(
            adding = d.p == null,
            initial = d.p?.let { FreeTv.languages(it.url) } ?: FreeTv.defaults(settings.randomLanguages),
            onDismiss = { dialog = null },
        ) { langs ->
            dialog = null
            scope.launch {
                val existing = d.p
                if (existing == null) {
                    val id = c.playlists.add(FreeTv.newPlaylist(langs), activate = true)
                    c.sync.refresh(id)
                    nav.openSection(Section.TV)
                } else {
                    c.playlists.update(existing.copy(url = FreeTv.url(langs)))
                    c.sync.restart(existing.id)
                }
            }
        }
        Dialog.ResetStats -> ConfirmDialog(
            title = "Reset watch stats?",
            message = "This deletes all watch time counted on this TV. Continue watching, favorites and Watch later aren't affected.",
            confirm = "Reset",
            onConfirm = {
                dialog = null
                scope.launch {
                    c.stats.clear()
                    statsVersion++
                }
            },
            onDismiss = { dialog = null },
        )
        Dialog.TmdbKey -> TextInputDialog(
            title = "TMDB API key",
            message = "Paste the API Key (32 characters) or the API Read Access Token from themoviedb.org → Settings → API.",
            label = "Key",
            initial = settings.tmdbKey.orEmpty(),
            onDismiss = { dialog = null },
        ) { key ->
            dialog = null
            scope.launch {
                c.settings.setTmdbKey(key)
                c.meta.clear()
            }
        }
        is Dialog.DeletePlaylist -> DeletePlaylistDialog(
            d.p,
            onConfirm = {
                dialog = null
                scope.launch {
                    if (d.p.id == active?.id) c.player.stop()
                    c.playlists.delete(d.p)
                    if (c.db.playlists().all().isEmpty()) nav.push(Route.PlaylistEdit(null, firstRun = true))
                    else {
                        // The removed row had focus; put it on the list again instead of the side rail.
                        repeat(3) { withFrameNanos { } }
                        runCatching { contentFocus.requestFocus() }
                    }
                }
            },
            onDismiss = { dialog = null },
        )
        Dialog.Decoder -> OptionsDialog(
            "Decoder",
            DecoderMode.entries.map { m ->
                DialogOption(decoderLabel(m), subtitle = decoderHint(m), selected = settings.decoderMode == m) {
                    dialog = null
                    scope.launch {
                        c.settings.setDecoderMode(m)
                        c.player.decoderMode = m
                        c.player.rebuild()
                    }
                }
            },
            onDismiss = { dialog = null },
        )
        Dialog.Buffer -> OptionsDialog(
            "Buffer before playing",
            listOf(3, 8, 15, 30).map { s ->
                DialogOption("$s seconds", subtitle = if (s == 15) "Default" else null, selected = settings.minBufferSec == s) {
                    dialog = null
                    scope.launch {
                        c.settings.setMinBufferSec(s)
                        c.player.minBufferSec = s
                        c.player.rebuild()
                    }
                }
            },
            onDismiss = { dialog = null },
        )
        Dialog.FutureDays -> OptionsDialog(
            "Days of guide ahead",
            listOf(1, 2, 3, 5, 7).map { n -> DialogOption("$n", selected = settings.epgFutureDays == n) { dialog = null; scope.launch { c.settings.setEpgFutureDays(n) } } },
            onDismiss = { dialog = null },
        )
        Dialog.PastDays -> OptionsDialog(
            "Days of guide to keep",
            listOf(1, 2, 3, 5, 7).map { n -> DialogOption("$n", selected = settings.epgPastDays == n) { dialog = null; scope.launch { c.settings.setEpgPastDays(n) } } },
            onDismiss = { dialog = null },
        )
        Dialog.VerifyForRemove -> PinDialog("Enter your PIN to remove it", onDismiss = { dialog = null }) { pin ->
            val ok = c.parental.verify(pin)
            if (ok) {
                c.parental.setPin(null)
                dialog = null
            }
            ok
        }
        Dialog.VerifyForChange -> PinDialog("Enter current PIN", onDismiss = { dialog = null }) { pin ->
            val ok = c.parental.verify(pin)
            if (ok) dialog = Dialog.NewPin
            ok
        }
        Dialog.NewPin -> PinDialog("Choose a 4-digit PIN", onDismiss = { dialog = null }) { pin ->
            newPin = pin
            dialog = Dialog.ConfirmPin
            true
        }
        Dialog.ConfirmPin -> PinDialog("Enter the PIN again", onDismiss = { dialog = null }) { pin ->
            if (pin == newPin) {
                c.parental.setPin(pin)
                dialog = null
                true
            } else false
        }
        is Dialog.Category -> {
            val item = d.item
            val p = active
            OptionsDialog(
                item.category.name,
                listOf(
                    DialogOption(if (item.locked) "Unlock (no PIN needed)" else "Lock (PIN needed)") {
                        dialog = null
                        if (p != null) scope.launch { c.flags.setLocked(p.id, item.category.type, item.category.id, !item.locked) }
                    },
                    DialogOption(if (item.hidden) "Show" else "Hide from lists") {
                        dialog = null
                        if (p != null) scope.launch { c.flags.setHidden(p.id, item.category.type, item.category.id, !item.hidden) }
                    },
                ),
                onDismiss = { dialog = null },
            )
        }
        null -> Unit
    }
}

private fun parentalItems(
    scope: androidx.compose.foundation.lazy.LazyListScope,
    hasPin: Boolean,
    unlocked: Boolean,
    active: PlaylistEntity?,
    vm: TvViewModel,
    onDialog: (Dialog) -> Unit,
    onLockNow: () -> Unit,
) = with(scope) {
    item {
        Text(
            "Locked categories need the PIN to open or play. Hidden categories only appear after the PIN is entered. " +
                "Adult categories are locked automatically once you set a PIN.",
            color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp),
        )
    }
    if (!hasPin) {
        item { MenuRow("Set a PIN", onClick = { onDialog(Dialog.NewPin) }) }
    } else {
        item { MenuRow("Change PIN", onClick = { onDialog(Dialog.VerifyForChange) }) }
        item { MenuRow("Remove PIN", subtitle = "Turns parental control off; locked categories open freely", onClick = { onDialog(Dialog.VerifyForRemove) }) }
        item {
            MenuRow(
                if (unlocked) "Lock now" else "Unlock for this session",
                subtitle = if (unlocked) "Locked content is visible until the app goes to the background" else null,
                onClick = { if (unlocked) onLockNow() else vm.requestUnlock { } },
            )
        }
        if (unlocked && active != null) {
            item { CategoryFlagsList(active, onDialog) }
        } else if (active != null) {
            item { Text("Unlock to manage categories.", color = Palette.TextFaint, modifier = Modifier.padding(12.dp)) }
        }
    }
}

@Composable
private fun CategoryFlagsList(active: PlaylistEntity, onDialog: (Dialog) -> Unit) {
    val c = LocalContext.current.container
    Column {
        listOf(ContentType.LIVE to "Live TV", ContentType.VOD to "Movies", ContentType.SERIES to "Series").forEach { (type, label) ->
            val cats by remember(active.id, type) { c.vod.categories(active.id, type) }.collectAsStateWithLifecycle(initialValue = emptyList())
            if (cats.isNotEmpty()) {
                SectionTitle(label, Modifier.padding(start = 12.dp, top = 12.dp))
                cats.forEach { cat ->
                    MenuRow(
                        cat.category.name,
                        trailing = listOfNotNull(if (cat.locked) "Locked" else null, if (cat.hidden) "Hidden" else null).joinToString(" · ").ifEmpty { null },
                        onClick = { onDialog(Dialog.Category(cat)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Toggle(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    MenuRow(title, trailing = if (value) "On" else "Off", onClick = { onChange(!value) })
}

private fun typeName(t: PlaylistType) = when (t) {
    PlaylistType.STALKER -> "STB portal"
    PlaylistType.XTREAM -> "Xtream Codes"
    PlaylistType.M3U -> "M3U"
}

private fun decoderLabel(m: DecoderMode) = when (m) {
    DecoderMode.ON -> "Hardware, FFmpeg audio fallback"
    DecoderMode.PREFER -> "Prefer FFmpeg audio"
    DecoderMode.OFF -> "Hardware only"
}

private fun decoderHint(m: DecoderMode) = when (m) {
    DecoderMode.ON -> "Recommended. Uses the TV's decoders; AC3/DTS fall back to software"
    DecoderMode.PREFER -> "Use if channels have no sound or crackle"
    DecoderMode.OFF -> "Only the TV's built-in decoders"
}

/** A theme choice: name, short description and its three main colors. */
@Composable
private fun ThemeRow(theme: AppTheme, selected: Boolean, onClick: () -> Unit) {
    TvSurface(onClick = onClick, selected = selected, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).background(theme.background).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                listOf(theme.surfaceFocus, theme.primary, theme.accent).forEach {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(it))
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(theme.name, style = MaterialTheme.typography.titleMedium)
                Text(theme.description, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
            if (selected) Text("In use", style = MaterialTheme.typography.labelLarge, color = Palette.Primary)
        }
    }
}
