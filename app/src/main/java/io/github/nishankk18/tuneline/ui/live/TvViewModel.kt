package io.github.nishankk18.tuneline.ui.live

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.CategoryWithFlags
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeSlim
import io.github.nishankk18.tuneline.data.prefs.Settings
import io.github.nishankk18.tuneline.data.repo.CatalogCounts
import io.github.nishankk18.tuneline.data.repo.Groups
import io.github.nishankk18.tuneline.data.repo.StatsTag
import io.github.nishankk18.tuneline.data.sync.SyncStatus
import io.github.nishankk18.tuneline.player.PlayKind
import io.github.nishankk18.tuneline.player.PlayRequest
import io.github.nishankk18.tuneline.ui.shell.CatchupTarget
import io.github.nishankk18.tuneline.ui.shell.PlaybackSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ChannelGroup(val id: String, val name: String, val locked: Boolean = false, val count: Int? = null)

data class NowNext(val now: ProgrammeEntity?, val next: ProgrammeEntity?)

data class Notice(val text: String, val durationMs: Long = 5_000)

data class PendingPin(val channel: ChannelEntity, val groupId: String?, val then: (() -> Unit)? = null)

/**
 * Activity-scoped state for Live TV and the guide: active playlist, groups, the channel being
 * watched and zapping. Shared so the guide and the live overlays always agree.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TvViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container

    val settings: StateFlow<Settings> = c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    /** null until the database has answered, so "no playlists yet" is never confused with "not loaded yet". */
    val savedPlaylists: StateFlow<List<PlaylistEntity>?> = c.playlists.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val playlists: StateFlow<List<PlaylistEntity>> = savedPlaylists.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** null until loaded. */
    val playlist: StateFlow<PlaylistEntity?> = c.playlists.active.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val playlistId = playlist.map { it?.id }.distinctUntilChanged()

    val unlocked: StateFlow<Boolean> = c.parental.unlocked

    val categories: StateFlow<List<CategoryWithFlags>> = playlistId.flatMapLatest { id ->
        id?.let { c.live.categories(it) } ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allChannels: StateFlow<List<ChannelEntity>> = playlistId.flatMapLatest { id ->
        id?.let { c.live.allChannels(it) } ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val favorites: StateFlow<List<ChannelEntity>> = playlistId.flatMapLatest { id ->
        id?.let { c.live.favorites(it) } ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val recents: StateFlow<List<ChannelEntity>> = playlistId.flatMapLatest { id ->
        id?.let { c.live.recents(it) } ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Channels by watch time over the last 30 days. */
    private val mostWatched: StateFlow<List<ChannelEntity>> = playlistId.flatMapLatest { id ->
        id?.let { c.stats.mostWatched(it) } ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val favoriteKeys: StateFlow<Set<String>> = favorites.map { list -> list.map { it.key }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val syncStatus: StateFlow<SyncStatus?> = combine(c.sync.status, playlistId) { map, id -> id?.let { map[it] } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Category flags resolved against the parental state: id -> (locked, hidden). */
    private val categoryState: StateFlow<Map<String, CategoryWithFlags>> = categories.map { list -> list.associateBy { it.category.id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val groups: StateFlow<List<ChannelGroup>> = combine(categories, unlocked, allChannels) { cats, unl, all ->
        val counts = all.groupingBy { it.categoryId }.eachCount()
        buildList {
            add(ChannelGroup(Groups.FAVORITES, "Favorites"))
            add(ChannelGroup(Groups.RECENTS, "Recently watched"))
            add(ChannelGroup(Groups.MOST_WATCHED, "Most watched"))
            add(ChannelGroup(Groups.ALL, "All channels", count = all.size))
            cats.filter { !it.hidden || unl }.forEach {
                add(ChannelGroup(it.category.id, it.category.name, it.locked, counts[it.category.id]))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val currentGroupId = MutableStateFlow(Groups.ALL)

    val current = MutableStateFlow<ChannelEntity?>(null)
    private var previous: ChannelEntity? = null

    val nowNext = MutableStateFlow(NowNext(null, null))

    val pendingPin = MutableStateFlow<PendingPin?>(null)

    /** The "switch playlist" picker (opened from the top of the side menu). */
    val playlistPicker = MutableStateFlow(false)

    /** Back stack; lives here so it survives anything that recreates the activity. */
    val nav = io.github.nishankk18.tuneline.ui.shell.Navigator()

    /** Bumped on every tune so the info bar re-shows. */
    val tuneEvents = MutableStateFlow(0)

    private var nowNextJob: Job? = null

    init {
        viewModelScope.launch {
            playlist.filterNotNull().map { it.id }.distinctUntilChanged().collect { id ->
                current.value = null
                previous = null
                c.sync.refreshIfStale(id)
                restoreLastChannel(id)
            }
        }
        viewModelScope.launch {
            // When the channel list first arrives (fresh install), pick something to play.
            allChannels.collect { list ->
                if (current.value == null && list.isNotEmpty()) playlist.value?.let { restoreLastChannel(it.id) }
                // Keep the current channel object fresh after a resync.
                current.value?.let { cur -> list.firstOrNull { it.key == cur.key }?.let { if (it != cur) current.value = it } }
            }
        }
    }

    private suspend fun restoreLastChannel(playlistId: Long) {
        val p = c.playlists.get(playlistId) ?: return
        val list = allChannels.value.takeIf { it.isNotEmpty() && it.first().playlistId == playlistId } ?: return
        val ch = p.lastChannelKey?.let { k -> list.firstOrNull { it.key == k } } ?: list.firstOrNull { !isLocked(it) } ?: return
        currentGroupId.value = p.lastGroupId?.takeIf { g ->
            g == Groups.ALL || g == Groups.FAVORITES || g == Groups.RECENTS || g == Groups.MOST_WATCHED || categoryState.value.containsKey(g)
        }
            ?: Groups.ALL
        if (current.value == null) {
            current.value = ch
            refreshNowNext(ch)
            if (settings.value.autoplayOnStart && !isLocked(ch)) tune(ch)
        }
    }

    fun channelsFor(groupId: String): Flow<List<ChannelEntity>> = when (groupId) {
        Groups.FAVORITES -> favorites
        Groups.RECENTS -> recents
        Groups.MOST_WATCHED -> mostWatched
        Groups.ALL -> combine(allChannels, categoryState, unlocked) { all, cats, unl ->
            if (unl) all else all.filter { cats[it.categoryId]?.hidden != true }
        }
        else -> allChannels.map { all -> all.filter { it.categoryId == groupId } }
    }

    fun isLocked(ch: ChannelEntity): Boolean {
        if (!settings.value.hasPin || unlocked.value) return false
        return categoryState.value[ch.categoryId]?.locked ?: ch.adult
    }

    fun isGroupLocked(groupId: String): Boolean {
        if (!settings.value.hasPin || unlocked.value) return false
        return categoryState.value[groupId]?.locked == true
    }

    // ------------------------------------------------------------------ playback

    private fun liveRequest(p: PlaylistEntity, ch: ChannelEntity, softwareVideo: Boolean = isSoftwareVideo(ch)): PlayRequest {
        val client = c.providers.get(p)
        return PlayRequest(
            id = "live:${ch.key}",
            kind = PlayKind.LIVE,
            title = ch.name,
            keepAlive = { client.keepAlive() },
            keepAliveSec = client.keepAliveIntervalSec,
            softwareVideo = softwareVideo,
            stats = StatsTag(p.id, ContentType.LIVE, ch.key, ch.name),
            resolve = { client.resolveLive(ch) },
        )
    }

    /** This channel is decoded with FFmpeg instead of the hardware decoder. */
    fun isSoftwareVideo(ch: ChannelEntity): Boolean = playlist.value?.let { settings.value.softwareVideo(it.id, ch.key) } == true

    /** Per-channel decoder switch; the channel restarts right away if it's the one playing. */
    fun setSoftwareVideo(ch: ChannelEntity, on: Boolean) {
        val p = playlist.value ?: return
        viewModelScope.launch {
            c.settings.setSoftwareVideo(p.id, ch.key, on)
            if (current.value?.key == ch.key) c.player.play(liveRequest(p, ch, softwareVideo = on))
        }
    }

    fun tune(ch: ChannelEntity, groupId: String? = null, debounceMs: Long = 0) {
        val p = playlist.value ?: return
        if (isLocked(ch)) {
            pendingPin.value = PendingPin(ch, groupId)
            return
        }
        if (groupId != null) currentGroupId.value = groupId
        if (current.value?.key != ch.key) previous = current.value
        current.value = ch
        tuneEvents.value++
        c.player.play(liveRequest(p, ch), debounceMs = debounceMs)
        refreshNowNext(ch)
        viewModelScope.launch {
            c.live.markWatched(p.id, ch.key)
            c.playlists.setLastChannel(p.id, ch.key, currentGroupId.value)
        }
    }

    /** Makes sure live TV is playing when the Live screen is shown (e.g. after leaving Movies). */
    fun ensureLivePlaying() {
        val ch = current.value ?: return
        val st = c.player.state.value
        val playingThis = st.request?.id == "live:${ch.key}"
        if (!playingThis && !isLocked(ch)) tune(ch)
    }

    fun zap(direction: Int) {
        viewModelScope.launch {
            val dir = if (settings.value.invertZap) -direction else direction
            val list = channelsFor(currentGroupId.value).first().filter { !isLocked(it) }
                .ifEmpty { allChannels.value.filter { !isLocked(it) } }
            if (list.isEmpty()) return@launch
            val idx = list.indexOfFirst { it.key == current.value?.key }
            val next = list[((if (idx < 0) 0 else idx + dir) % list.size + list.size) % list.size]
            tune(next, debounceMs = 350)
        }
    }

    fun previousChannel() {
        previous?.let { tune(it) }
    }

    fun tuneNumber(number: Int): Boolean {
        val list = allChannels.value
        val ch = list.firstOrNull { it.number == number } ?: list.getOrNull(number - 1) ?: return false
        tune(ch)
        return true
    }

    /** Verifies the PIN for [pendingPin] and runs what was waiting on it. */
    suspend fun submitPin(pin: String): Boolean {
        val ok = c.parental.verify(pin)
        if (ok) {
            val pending = pendingPin.value
            pendingPin.value = null
            pending?.let { p -> p.then?.invoke() ?: tune(p.channel, p.groupId) }
        }
        return ok
    }

    /** Runs [then] right away if nothing is locked, otherwise after the PIN is entered. */
    fun requestUnlock(then: () -> Unit) {
        if (!settings.value.hasPin || unlocked.value) {
            then()
            return
        }
        val ch = current.value ?: allChannels.value.firstOrNull()
            ?: ChannelEntity(0, "", "", 0, "", null, null, "", sort = 0)
        pendingPin.value = PendingPin(ch, null, then)
    }

    fun toggleFavorite(ch: ChannelEntity) {
        val p = playlist.value ?: return
        viewModelScope.launch { c.live.toggleFavorite(p.id, ch.key) }
    }

    fun toggleGroupLock(groupId: String) {
        val p = playlist.value ?: return
        val cat = categoryState.value[groupId] ?: return
        viewModelScope.launch { c.flags.setLocked(p.id, ContentType.LIVE, groupId, !cat.locked) }
    }

    // ------------------------------------------------------------------ EPG

    private fun refreshNowNext(ch: ChannelEntity) {
        nowNextJob?.cancel()
        nowNextJob = viewModelScope.launch {
            nowNext.value = NowNext(null, null)
            while (isActive) {
                val p = playlist.value ?: break
                val now = System.currentTimeMillis() / 1000
                val list = runCatching { c.live.channelProgrammes(p, ch, now - 3600, now + 12 * 3600) }.getOrDefault(emptyList())
                val cur = list.firstOrNull { it.start <= now && it.end > now }
                val next = list.firstOrNull { it.start >= (cur?.end ?: now) }
                nowNext.value = NowNext(cur, next)
                val wait = ((cur?.end ?: (now + 60)) - now).coerceIn(15, 300)
                delay(wait * 1000)
            }
        }
    }

    suspend fun nowPlaying(keys: List<String>): Map<String, ProgrammeSlim> {
        val p = playlist.value ?: return emptyMap()
        return c.live.nowPlaying(p, keys, System.currentTimeMillis() / 1000)
    }

    suspend fun programmesFor(ch: ChannelEntity, from: Long, to: Long): List<ProgrammeEntity> {
        val p = playlist.value ?: return emptyList()
        return c.live.channelProgrammes(p, ch, from, to)
    }

    suspend fun ensureArchive(ch: ChannelEntity, days: Int) {
        val p = playlist.value ?: return
        c.live.ensureArchive(p, ch, days)
    }

    suspend fun guideWindow(keys: List<String>, from: Long, to: Long): List<ProgrammeSlim> {
        val p = playlist.value ?: return emptyList()
        return c.live.window(p, keys, from, to)
    }

    suspend fun programme(rowId: Long) = c.live.programme(rowId)

    fun canCatchup(ch: ChannelEntity, prog: ProgrammeEntity): Boolean {
        val now = System.currentTimeMillis() / 1000
        if (ch.archiveDays <= 0 || prog.start >= now) return false
        if (prog.start < now - ch.archiveDays * 86_400L) return false
        // Stalker needs the programme id from its own guide.
        return playlist.value?.type != io.github.nishankk18.tuneline.data.db.PlaylistType.STALKER || prog.extId != null
    }

    fun catchupSession(ch: ChannelEntity, prog: ProgrammeEntity, offsetSec: Long = 0): PlaybackSession? {
        val p = playlist.value ?: return null
        val client = c.providers.get(p)
        val request = PlayRequest(
            id = "catchup:${ch.key}:${prog.start}:$offsetSec",
            kind = PlayKind.CATCHUP,
            title = prog.title.ifBlank { ch.name },
            subtitle = ch.name,
            softwareVideo = isSoftwareVideo(ch),
            stats = StatsTag(p.id, ContentType.LIVE, ch.key, ch.name),
            resolve = { client.resolveCatchup(ch, prog, offsetSec) ?: error("No archive for this programme") },
        )
        return PlaybackSession(request, catchup = CatchupTarget(ch, prog))
    }

    fun refreshPlaylist() {
        playlist.value?.let { c.sync.refresh(it.id) }
    }

    /** Non-saveable data a screen keeps while it sits in the back stack (e.g. search results). */
    val screenCache = HashMap<String, Any>()

    private class PagerSlot(val key: String, val scope: CoroutineScope, val flow: Flow<*>)
    private val pagerSlots = HashMap<ContentType, PagerSlot>()

    /**
     * Paged poster grids outlive their screen, so coming back from a details page shows the
     * same items at the same scroll position. One slot per content type; a new category replaces it.
     */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> pager(type: ContentType, key: String, create: () -> Flow<PagingData<T>>): Flow<PagingData<T>> {
        pagerSlots[type]?.let { slot ->
            if (slot.key == key) return slot.flow as Flow<PagingData<T>>
            slot.scope.cancel()
        }
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        val flow = create().cachedIn(scope)
        pagerSlots[type] = PagerSlot(key, scope, flow)
        return flow
    }

    private val _messages = MutableSharedFlow<Notice>(extraBufferCapacity = 4)

    /** Short app-wide notices (shown as a toast by the shell). */
    val messages: SharedFlow<Notice> = _messages

    /** Short confirmation at the bottom of the screen ("Added … to Watch later"). */
    fun notify(text: String, durationMs: Long = 2_500) {
        _messages.tryEmit(Notice(text, durationMs))
    }

    /**
     * Manual refresh from the side menu: reloads channels, movies, series and the guide from the
     * provider right now (ignoring the usual schedule) and reports what changed.
     */
    fun forceRefresh() {
        val p = playlist.value ?: return
        if (syncStatus.value is SyncStatus.Running) {
            _messages.tryEmit(Notice("Already refreshing…"))
            return
        }
        viewModelScope.launch {
            val before = c.playlists.counts(p.id)
            c.vod.clearCaches()
            c.sync.refresh(p.id).join()
            screenCache.clear()
            when (val s = c.sync.status.value[p.id]) {
                is SyncStatus.Failed -> _messages.emit(Notice("Refresh failed: ${s.message}"))
                is SyncStatus.Done -> _messages.emit(Notice(refreshSummary(before, c.playlists.counts(p.id))))
                else -> Unit
            }
        }
    }

    private fun refreshSummary(before: CatalogCounts, after: CatalogCounts): String {
        fun part(now: Int, old: Int, what: String): String? {
            if (now == 0 && old == 0) return null
            val d = now - old
            val change = when {
                d > 0 -> " (+%,d)".format(d)
                d < 0 -> " (−%,d)".format(-d)
                else -> ""
            }
            return "%,d %s%s".format(now, what, change)
        }
        val parts = listOfNotNull(
            part(after.channels, before.channels, "channels"),
            part(after.movies, before.movies, "movies"),
            part(after.series, before.series, "series"),
        )
        return if (parts.isEmpty()) "Refreshed" else "Refreshed · " + parts.joinToString(" · ")
    }

    fun switchPlaylist(id: Long) {
        viewModelScope.launch {
            c.player.stop()
            c.playlists.setActive(id)
        }
    }

    fun channelByKey(key: String): ChannelEntity? = allChannels.value.firstOrNull { it.key == key }
}
