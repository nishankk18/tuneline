package io.github.nishankk18.tuneline.data.repo

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.withTransaction
import io.github.nishankk18.tuneline.data.db.AppDatabase
import io.github.nishankk18.tuneline.data.db.CategoryFlagEntity
import io.github.nishankk18.tuneline.data.db.CategoryWithFlags
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.EpisodeEntity
import io.github.nishankk18.tuneline.data.db.FavoriteEntity
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeSlim
import io.github.nishankk18.tuneline.data.db.ProgressEntity
import io.github.nishankk18.tuneline.data.db.RecentEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.data.db.WatchLaterEntity
import io.github.nishankk18.tuneline.data.prefs.SettingsStore
import io.github.nishankk18.tuneline.provider.Page
import io.github.nishankk18.tuneline.provider.ProviderFactory
import io.github.nishankk18.tuneline.provider.SeriesDetails
import io.github.nishankk18.tuneline.provider.VodDetails
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

/** Special channel-list groups shown above provider categories. */
object Groups {
    const val FAVORITES = "__fav__"
    const val WATCH_LATER = "__later__"
    const val MOST_WATCHED = "__most__"
    const val RECENTS = "__recent__"
    const val ALL = "__all__"
}

class PlaylistRepository(
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val providers: ProviderFactory,
) {
    val playlists: Flow<List<PlaylistEntity>> = db.playlists().observeAll()

    @OptIn(ExperimentalCoroutinesApi::class)
    val active: Flow<PlaylistEntity?> = settings.flow.flatMapLatest { s ->
        s.activePlaylistId?.let { db.playlists().observe(it) } ?: flowOf(null)
    }

    suspend fun get(id: Long) = db.playlists().get(id)

    /** Saves a new playlist; it becomes the active one unless [activate] is false. */
    suspend fun add(p: PlaylistEntity, activate: Boolean = true): Long {
        val id = db.playlists().insert(p)
        if (activate || settings.current().activePlaylistId == null) settings.setActivePlaylist(id)
        return id
    }

    suspend fun update(p: PlaylistEntity) {
        db.playlists().update(p)
        providers.invalidate(p.id)
    }

    suspend fun setActive(id: Long) = settings.setActivePlaylist(id)

    suspend fun delete(p: PlaylistEntity) {
        db.withTransaction {
            db.programmes().deleteAll(p.id)
            db.programmes().clearGuideMap(p.id)
            db.channels().deleteAll(p.id)
            db.categories().deleteAll(p.id)
            db.vod().deleteAll(p.id)
            db.series().deleteAll(p.id)
            db.series().deleteAllEpisodes(p.id)
            db.user().deleteFavorites(p.id)
            db.user().deleteWatchLater(p.id)
            db.user().deleteRecents(p.id)
            db.user().deleteProgress(p.id)
            db.user().deleteFlags(p.id)
            db.playlists().delete(p)
        }
        providers.invalidate(p.id)
        val s = settings.current()
        // Fall back to the playlist used most recently (synced last), not just the oldest one.
        if (s.activePlaylistId == p.id) settings.setActivePlaylist(db.playlists().all().maxByOrNull { it.lastCatalogSync }?.id)
    }

    suspend fun setLastChannel(playlistId: Long, key: String, group: String?) =
        db.playlists().setLastChannel(playlistId, key, group)

    suspend fun counts(playlistId: Long) = CatalogCounts(
        channels = db.channels().count(playlistId),
        movies = db.vod().count(playlistId),
        series = db.series().count(playlistId),
    )
}

data class CatalogCounts(val channels: Int, val movies: Int, val series: Int)

class LiveRepository(private val db: AppDatabase, private val providers: ProviderFactory) {

    fun categories(playlistId: Long): Flow<List<CategoryWithFlags>> = db.categories().observe(playlistId, ContentType.LIVE)

    fun allChannels(playlistId: Long): Flow<List<ChannelEntity>> = db.channels().observeAll(playlistId)

    fun favorites(playlistId: Long): Flow<List<ChannelEntity>> = db.channels().observeFavorites(playlistId)

    fun recents(playlistId: Long): Flow<List<ChannelEntity>> = db.channels().observeRecents(playlistId)

    fun favoriteKeys(playlistId: Long): Flow<List<String>> = db.user().observeFavoriteKeys(playlistId, ContentType.LIVE)

    suspend fun channel(playlistId: Long, key: String) = db.channels().get(playlistId, key)

    suspend fun byNumber(playlistId: Long, number: Int) = db.channels().byNumber(playlistId, number)

    suspend fun toggleFavorite(playlistId: Long, key: String, type: ContentType = ContentType.LIVE): Boolean {
        val fav = db.user().isFavorite(playlistId, type, key)
        if (fav) db.user().removeFavorite(playlistId, type, key) else db.user().addFavorite(FavoriteEntity(playlistId, type, key))
        return !fav
    }

    suspend fun isFavorite(playlistId: Long, key: String, type: ContentType = ContentType.LIVE) =
        db.user().isFavorite(playlistId, type, key)

    suspend fun markWatched(playlistId: Long, key: String) {
        db.user().addRecent(RecentEntity(playlistId, key))
        db.user().trimRecents(playlistId)
    }

    // channel key -> guide key for the current guide generation (XMLTV guides are shared by channel copies).
    @Volatile private var guideCache: Triple<Long, Int, Map<String, String>>? = null

    private suspend fun guideMap(p: PlaylistEntity): Map<String, String> {
        guideCache?.let { (pid, gen, map) -> if (pid == p.id && gen == p.epgGen) return map }
        val map = db.programmes().guideMap(p.id).associate { it.channelKey to it.guideKey }
        guideCache = Triple(p.id, p.epgGen, map)
        return map
    }

    private suspend fun guideKey(p: PlaylistEntity, channelKey: String) = guideMap(p)[channelKey] ?: channelKey

    /** Programmes overlapping [from, to) for channel [keys]; chunks to stay under SQLite's variable limit. */
    suspend fun window(playlist: PlaylistEntity, keys: List<String>, from: Long, to: Long): List<ProgrammeSlim> {
        val map = guideMap(playlist)
        val byGuide = keys.groupBy { map[it] ?: it }
        return byGuide.keys.toList().chunked(500)
            .flatMap { db.programmes().window(playlist.id, playlist.epgGen, it, from, to) }
            .flatMap { row -> byGuide[row.channelKey].orEmpty().map { ck -> if (ck == row.channelKey) row else row.copy(channelKey = ck) } }
    }

    suspend fun nowPlaying(playlist: PlaylistEntity, keys: List<String>, now: Long): Map<String, ProgrammeSlim> {
        val map = guideMap(playlist)
        val byGuide = keys.groupBy { map[it] ?: it }
        val rows = byGuide.keys.toList().chunked(500).flatMap { db.programmes().nowPlaying(playlist.id, playlist.epgGen, it, now) }
        val out = HashMap<String, ProgrammeSlim>(keys.size)
        for (row in rows) for (ck in byGuide[row.channelKey].orEmpty()) out[ck] = row.copy(channelKey = ck)
        return out
    }

    suspend fun programme(rowId: Long) = db.programmes().get(rowId)

    /** Programmes for one channel; falls back to the provider's short EPG when the guide is empty. */
    suspend fun channelProgrammes(playlist: PlaylistEntity, channel: ChannelEntity, from: Long, to: Long): List<ProgrammeEntity> {
        val now = System.currentTimeMillis() / 1000
        val key = guideKey(playlist, channel.key)
        var list = db.programmes().forChannel(playlist.id, playlist.epgGen, key, from, to)
        if (list.none { it.end > now }) {
            val fetched = runCatching { providers.get(playlist).shortEpg(channel, playlist.epgGen) }.getOrDefault(emptyList())
            if (fetched.isNotEmpty()) {
                db.programmes().insertAll(fetched.filter { f -> list.none { it.start == f.start } }.map { it.copy(channelKey = key) })
                list = db.programmes().forChannel(playlist.id, playlist.epgGen, key, from, to)
            }
        }
        return list.map { it.copy(channelKey = channel.key) }
    }

    /** Loads past days on demand for providers whose bulk guide has no history (Stalker catch-up). */
    suspend fun ensureArchive(playlist: PlaylistEntity, channel: ChannelEntity, days: Int) {
        if (channel.archiveDays <= 0) return
        val now = System.currentTimeMillis() / 1000
        val key = guideKey(playlist, channel.key)
        val existing = db.programmes().forChannel(playlist.id, playlist.epgGen, key, now - days * 86_400L, now)
        if (existing.size > 4 * days) return
        val client = providers.get(playlist)
        val today = LocalDate.now(ZoneId.systemDefault())
        val fetched = (0..days.coerceAtMost(channel.archiveDays)).flatMap { d ->
            runCatching { client.archiveEpg(channel, today.minusDays(d.toLong()), playlist.epgGen) }.getOrDefault(emptyList())
        }
        if (fetched.isEmpty()) return
        val starts = existing.map { it.start }.toHashSet()
        db.programmes().insertAll(fetched.filter { it.start !in starts }.distinctBy { it.start }.map { it.copy(channelKey = key) })
    }

    suspend fun search(playlistId: Long, q: String): List<ChannelEntity> {
        val p = SearchPattern(q)
        return if (p.isEmpty) emptyList() else db.channels().search(playlistId, p.contains, p.prefix, SEARCH_LIMIT)
    }
}

class VodRepository(private val db: AppDatabase, private val providers: ProviderFactory) {

    fun categories(playlistId: Long, type: ContentType): Flow<List<CategoryWithFlags>> = db.categories().observe(playlistId, type)

    /** [members]: the categories a grouped entry ("All English") stands for. */
    fun movies(playlist: PlaylistEntity, categoryId: String?, search: String? = null, members: List<String>? = null): Flow<PagingData<VodEntity>> {
        val config = PagingConfig(pageSize = 60, prefetchDistance = 30, enablePlaceholders = false)
        val client = providers.get(playlist)
        return if (client.vodIsPaged && categoryId != Groups.FAVORITES && categoryId != Groups.WATCH_LATER) {
            Pager(config) { NetworkPagingSource { page -> client.vodPage(categoryId?.takeIf { it != Groups.ALL }, page, search) } }.flow
        } else {
            Pager(config) {
                when (categoryId) {
                    null, Groups.ALL -> db.vod().pageRecent(playlist.id)
                    Groups.FAVORITES -> db.vod().pageFavorites(playlist.id)
                    Groups.WATCH_LATER -> db.vod().pageWatchLater(playlist.id)
                    else -> if (members != null) db.vod().pageByCategories(playlist.id, members) else db.vod().pageByCategory(playlist.id, categoryId)
                }
            }.flow
        }
    }

    /** [members]: the categories a grouped entry ("All English") stands for. */
    fun series(playlist: PlaylistEntity, categoryId: String?, search: String? = null, members: List<String>? = null): Flow<PagingData<SeriesEntity>> {
        val config = PagingConfig(pageSize = 60, prefetchDistance = 30, enablePlaceholders = false)
        val client = providers.get(playlist)
        return if (client.vodIsPaged && categoryId != Groups.FAVORITES && categoryId != Groups.WATCH_LATER) {
            Pager(config) { NetworkPagingSource { page -> client.seriesPage(categoryId?.takeIf { it != Groups.ALL }, page, search) } }.flow
        } else {
            Pager(config) {
                when (categoryId) {
                    null, Groups.ALL -> db.series().pageRecent(playlist.id)
                    Groups.FAVORITES -> db.series().pageFavorites(playlist.id)
                    Groups.WATCH_LATER -> db.series().pageWatchLater(playlist.id)
                    else -> if (members != null) db.series().pageByCategories(playlist.id, members) else db.series().pageByCategory(playlist.id, categoryId)
                }
            }.flow
        }
    }

    fun watchLaterKeys(playlistId: Long, type: ContentType): Flow<List<String>> = db.user().observeWatchLaterKeys(playlistId, type)

    suspend fun isWatchLater(playlistId: Long, key: String, type: ContentType) = db.user().isWatchLater(playlistId, type, key)

    /** Adds to or removes from Watch later; returns true when it's now in the list. */
    suspend fun toggleWatchLater(playlistId: Long, key: String, type: ContentType): Boolean {
        val saved = db.user().isWatchLater(playlistId, type, key)
        if (saved) db.user().removeWatchLater(playlistId, type, key) else db.user().addWatchLater(WatchLaterEntity(playlistId, type, key))
        return !saved
    }

    /**
     * Makes sure a title you save is in the database (Stalker loads movies page by page, so it may
     * not be). Never overwrites a stored row: writing back an older copy during a catalog update
     * would give it the old sync generation, and the update's cleanup would then delete it.
     */
    suspend fun cacheForFavorites(vod: VodEntity) = db.vod().insertIfMissing(listOf(vod))
    suspend fun cacheForFavorites(series: SeriesEntity) = db.series().insertIfMissing(listOf(series))

    // Details are fetched on demand; keep recent ones so revisits are instant and survive a flaky panel.
    private val detailsCache = object : LinkedHashMap<String, VodDetails>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, VodDetails>?) = size > 300
    }

    suspend fun vodDetails(playlist: PlaylistEntity, vod: VodEntity): VodDetails? {
        val key = "${playlist.id}/${vod.id}"
        synchronized(detailsCache) { detailsCache[key] }?.let { return it }
        repeat(2) { attempt ->
            val d = runCatching { providers.get(playlist).vodDetails(vod) }.getOrNull()
            if (d != null && (d.plot != null || d.backdrop != null || d.cast != null)) {
                synchronized(detailsCache) { detailsCache[key] = d }
                return d
            }
            if (attempt == 0) kotlinx.coroutines.delay(800)
        }
        return null
    }

    private val seriesCache = object : LinkedHashMap<String, SeriesDetails>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SeriesDetails>?) = size > 100
    }

    /** Last fetched details (memory) or episodes saved in the database, for an instant first paint. */
    suspend fun cachedSeriesDetails(playlist: PlaylistEntity, series: SeriesEntity): SeriesDetails? {
        synchronized(seriesCache) { seriesCache["${playlist.id}/${series.id}"] }?.let { return it }
        val eps = db.series().episodes(playlist.id, series.id)
        return if (eps.isEmpty()) null else SeriesDetails(VodDetails(plot = series.plot, poster = series.poster), eps)
    }

    suspend fun seriesDetails(playlist: PlaylistEntity, series: SeriesEntity): SeriesDetails {
        val client = providers.get(playlist)
        val cached = db.series().episodes(playlist.id, series.id)
        return try {
            val details = client.seriesDetails(series, 0)
            val result = if (details.episodes.isNotEmpty()) {
                db.series().deleteEpisodes(playlist.id, series.id)
                db.series().upsertEpisodes(details.episodes)
                details
            } else {
                details.copy(episodes = cached)
            }
            synchronized(seriesCache) { seriesCache["${playlist.id}/${series.id}"] = result }
            result
        } catch (e: Exception) {
            if (cached.isNotEmpty()) SeriesDetails(VodDetails(plot = series.plot, poster = series.poster), cached) else throw e
        }
    }

    /** The episode of [seriesId] watched most recently, if any. */
    suspend fun lastWatchedEpisode(playlistId: Long, seriesId: String, episodes: List<EpisodeEntity>): EpisodeEntity? {
        val byKey = episodes.associateBy { "$seriesId/${it.id}" }
        return db.user().progressForPrefix(playlistId, ContentType.SERIES, "$seriesId/").firstNotNullOfOrNull { byKey[it.itemKey] }
    }

    fun progress(playlistId: Long, type: ContentType): Flow<List<ProgressEntity>> = db.user().observeProgress(playlistId, type)

    fun episodeCounts(playlistId: Long): Flow<Map<String, Int>> =
        db.series().observeEpisodeCounts(playlistId).map { list -> list.associate { it.seriesId to it.episodes } }

    suspend fun seriesByIds(playlistId: Long, ids: List<String>): Map<String, SeriesEntity> =
        if (ids.isEmpty()) emptyMap() else db.series().getMany(playlistId, ids).associateBy { it.id }

    /** "Remove from Continue watching" for a series: forgets all its episodes' progress. */
    suspend fun clearSeriesProgress(playlistId: Long, seriesId: String) =
        db.user().clearProgressPrefix(playlistId, ContentType.SERIES, "$seriesId/")

    suspend fun progressFor(playlistId: Long, type: ContentType, key: String) = db.user().progress(playlistId, type, key)

    suspend fun saveProgress(p: ProgressEntity) = db.user().saveProgress(p)

    suspend fun clearProgress(playlistId: Long, type: ContentType, key: String) = db.user().clearProgress(playlistId, type, key)

    suspend fun searchMovies(playlist: PlaylistEntity, q: String): List<VodEntity> {
        val client = providers.get(playlist)
        if (client.vodIsPaged) return runCatching { client.vodPage(null, 1, q).items }.getOrDefault(emptyList())
        val p = SearchPattern(q)
        return if (p.isEmpty) emptyList() else db.vod().search(playlist.id, p.contains, p.prefix, SEARCH_LIMIT)
    }

    suspend fun searchSeries(playlist: PlaylistEntity, q: String): List<SeriesEntity> {
        val client = providers.get(playlist)
        if (client.vodIsPaged) return runCatching { client.seriesPage(null, 1, q).items }.getOrDefault(emptyList())
        val p = SearchPattern(q)
        return if (p.isEmpty) emptyList() else db.series().search(playlist.id, p.contains, p.prefix, SEARCH_LIMIT)
    }

    /** Forget fetched details so a manual refresh shows the provider's latest plots and episodes. */
    fun clearCaches() {
        synchronized(detailsCache) { detailsCache.clear() }
        synchronized(seriesCache) { seriesCache.clear() }
    }

    suspend fun vod(playlistId: Long, id: String) = db.vod().get(playlistId, id)
    suspend fun seriesById(playlistId: Long, id: String) = db.series().get(playlistId, id)
    suspend fun episodes(playlistId: Long, seriesId: String): List<EpisodeEntity> = db.series().episodes(playlistId, seriesId)
}

class CategoryFlagsRepository(private val db: AppDatabase) {
    suspend fun setLocked(playlistId: Long, type: ContentType, categoryId: String, locked: Boolean) {
        val cur = db.categories().flag(playlistId, type, categoryId)
        db.categories().upsertFlag((cur ?: CategoryFlagEntity(playlistId, type, categoryId)).copy(locked = locked))
    }

    suspend fun setHidden(playlistId: Long, type: ContentType, categoryId: String, hidden: Boolean) {
        val cur = db.categories().flag(playlistId, type, categoryId)
        db.categories().upsertFlag((cur ?: CategoryFlagEntity(playlistId, type, categoryId)).copy(hidden = hidden))
    }
}

/** Paging over a provider's network API (Stalker VOD), pages numbered from 1. */
class NetworkPagingSource<T : Any>(private val load: suspend (Int) -> Page<T>) : PagingSource<Int, T>() {
    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val page = params.key ?: 1
        return try {
            val result = load(page)
            LoadResult.Page(result.items, if (page == 1) null else page - 1, if (result.hasMore) page + 1 else null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }
}
