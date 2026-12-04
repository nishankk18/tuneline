package io.github.nishankk18.tuneline.data.sync

import android.util.Log
import androidx.room.withTransaction
import io.github.nishankk18.tuneline.data.db.AppDatabase
import io.github.nishankk18.tuneline.data.db.CategoryEntity
import io.github.nishankk18.tuneline.data.db.ChannelGuideEntity
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.EpisodeEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.data.prefs.SettingsStore
import io.github.nishankk18.tuneline.provider.CatalogSink
import io.github.nishankk18.tuneline.provider.EpgSink
import io.github.nishankk18.tuneline.provider.ProviderFactory
import io.github.nishankk18.tuneline.provider.epg.EpgWindow
import io.github.nishankk18.tuneline.provider.epg.XmltvImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data class Running(val stage: String) : SyncStatus
    data class Failed(val message: String) : SyncStatus
    data class Done(val at: Long) : SyncStatus
}

/**
 * Pulls catalog and guide data from a provider into Room.
 * Rows are written with a new generation number and stale rows are removed only after a
 * successful run, so the UI keeps showing the old data while a refresh is in progress.
 */
class SyncManager(
    private val db: AppDatabase,
    private val providers: ProviderFactory,
    private val settings: SettingsStore,
    private val xmltv: XmltvImporter,
    private val scope: CoroutineScope,
) {
    private val _status = MutableStateFlow<Map<Long, SyncStatus>>(emptyMap())
    val status: StateFlow<Map<Long, SyncStatus>> = _status

    private val locks = HashMap<Long, Mutex>()
    private val jobs = HashMap<Long, Job>()

    private fun lockFor(id: Long) = synchronized(locks) { locks.getOrPut(id) { Mutex() } }

    private fun set(id: Long, s: SyncStatus) = _status.update { it + (id to s) }

    /** Starts a background refresh unless one is already running for this playlist. */
    fun refresh(playlistId: Long, catalog: Boolean = true, epg: Boolean = true): Job = synchronized(jobs) {
        jobs[playlistId]?.takeIf { it.isActive }?.let { return it }
        scope.launch { run(playlistId, catalog, epg) }.also { jobs[playlistId] = it }
    }

    /**
     * Like [refresh], but a sync that's already running is cancelled and started over: the
     * playlist's settings changed (e.g. Free TV languages), so it would load the old ones.
     */
    fun restart(playlistId: Long): Job = synchronized(jobs) {
        jobs[playlistId]?.cancel()
        scope.launch { run(playlistId, catalog = true, epg = true) }.also { jobs[playlistId] = it }
    }

    /** Refreshes whatever is older than its max age. */
    suspend fun refreshIfStale(playlistId: Long) {
        val p = db.playlists().get(playlistId) ?: return
        val now = System.currentTimeMillis()
        val catalogStale = now - p.lastCatalogSync > CATALOG_MAX_AGE_MS || db.channels().count(playlistId) == 0
        val epgStale = now - p.lastEpgSync > EPG_MAX_AGE_MS
        if (catalogStale || epgStale) refresh(playlistId, catalogStale, epgStale || catalogStale)
    }

    suspend fun run(playlistId: Long, catalog: Boolean, epg: Boolean) = lockFor(playlistId).withLock {
        try {
            if (catalog) syncCatalog(playlistId)
            if (epg) syncEpg(playlistId)
            set(playlistId, SyncStatus.Done(System.currentTimeMillis()))
        } catch (e: CancellationException) {
            set(playlistId, SyncStatus.Idle)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "sync failed", e)
            set(playlistId, SyncStatus.Failed(e.message ?: e.javaClass.simpleName))
        }
    }

    private suspend fun syncCatalog(playlistId: Long) {
        val playlist = db.playlists().get(playlistId) ?: return
        val client = providers.get(playlist)
        set(playlistId, SyncStatus.Running("Logging in"))
        val account = client.login()
        val gen = (System.currentTimeMillis() / 1000).toInt()
        val started = System.currentTimeMillis()
        var channels = 0
        var vods = 0
        var seriesCount = 0

        val sink = object : CatalogSink {
            override suspend fun categories(type: ContentType, items: List<CategoryEntity>) {
                db.categories().upsert(items)
            }

            override suspend fun channels(batch: List<ChannelEntity>) {
                db.channels().upsert(batch)
                channels += batch.size
                set(playlistId, SyncStatus.Running("Loading channels ($channels)"))
            }

            override suspend fun vods(batch: List<VodEntity>) {
                db.vod().upsert(batch)
                vods += batch.size
                set(playlistId, SyncStatus.Running("Loading movies ($vods)"))
            }

            override suspend fun series(batch: List<SeriesEntity>) {
                db.series().upsert(batch)
                seriesCount += batch.size
                set(playlistId, SyncStatus.Running("Loading series ($seriesCount)"))
            }

            override suspend fun episodes(batch: List<EpisodeEntity>) {
                db.series().upsertEpisodes(batch)
            }
        }

        set(playlistId, SyncStatus.Running("Loading channels"))
        val result = client.syncCatalog(sink, gen)
        Log.i(TAG, "catalog: $channels channels, $vods movies, $seriesCount series in ${(System.currentTimeMillis() - started) / 1000}s")

        db.withTransaction {
            db.channels().deleteStale(playlistId, gen)
            db.categories().deleteStale(playlistId, ContentType.LIVE, gen)
            db.categories().deleteStale(playlistId, ContentType.VOD, gen)
            db.categories().deleteStale(playlistId, ContentType.SERIES, gen)
            if (!client.vodIsPaged) {
                db.vod().deleteStale(playlistId, gen)
                db.series().deleteStale(playlistId, gen)
                db.series().deleteStaleEpisodes(playlistId, gen)
            }
            db.playlists().setCatalogSynced(playlistId, System.currentTimeMillis(), account.expires)
            val latest = db.playlists().get(playlistId)
            if (latest != null && latest.detectedEpgUrl != result.epgUrl.orEmpty()) {
                db.playlists().update(latest.copy(detectedEpgUrl = result.epgUrl.orEmpty()))
            }
        }
    }

    private suspend fun syncEpg(playlistId: Long) {
        val playlist = db.playlists().get(playlistId) ?: return
        val client = providers.get(playlist)
        val s = settings.current()
        val channels = db.channels().all(playlistId)
        if (channels.isEmpty()) return

        val newGen = playlist.epgGen + 1
        db.programmes().deleteGen(playlistId, newGen)
        var count = 0
        val sink = object : EpgSink {
            override suspend fun programmes(batch: List<ProgrammeEntity>) {
                db.programmes().insertAll(batch)
                count += batch.size
                set(playlistId, SyncStatus.Running("Loading TV guide ($count)"))
            }
        }

        val now = System.currentTimeMillis() / 1000
        val window = EpgWindow(nowSec = now, futureDays = s.epgFutureDays.coerceIn(1, 7), maxPastDays = maxOf(s.epgPastDays, 1).coerceAtMost(7))
        val started = System.currentTimeMillis()

        val urls = playlist.epgUrl.ifBlank { client.defaultEpgUrl ?: playlist.detectedEpgUrl }
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }

        set(playlistId, SyncStatus.Running("Loading TV guide"))
        val guideMap = HashMap<String, String>()
        var ok = false
        var lastError: Exception? = null
        for (url in urls) {
            try {
                xmltv.import(url, client.requestHeaders, playlistId, channels, sink, newGen, window, playlist.epgShiftMinutes, guideMap)
                ok = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "XMLTV import failed: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        if (count == 0) {
            // Provider's own guide (Stalker) is stored under the channel keys, so no guide map.
            guideMap.clear()
            ok = try {
                client.syncEpg(channels, sink, newGen, s.epgPastDays, window.futureDays) || ok
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                ok
            }
        }
        Log.i(TAG, "guide: $count programmes for ${guideMap.size} channels (${guideMap.values.toSet().size} guides) in ${(System.currentTimeMillis() - started) / 1000}s")

        if (ok && count > 0) {
            db.withTransaction {
                db.playlists().setEpgSynced(playlistId, System.currentTimeMillis(), newGen)
                db.programmes().deleteOtherGens(playlistId, newGen)
                db.programmes().clearGuideMap(playlistId)
                guideMap.entries.chunked(5000).forEach { part ->
                    db.programmes().insertGuideMap(part.map { ChannelGuideEntity(playlistId, it.key, it.value) })
                }
            }
            // Which groups have a guide, so "no guide data" reports can be checked from logcat.
            runCatching {
                Log.i(TAG, "guide coverage: " + db.programmes().guideCoverage(playlistId).joinToString { "${it.name} ${it.channels}" })
            }
        } else {
            db.programmes().deleteGen(playlistId, newGen)
            // Remember the attempt so a missing guide doesn't retrigger a download on every launch.
            db.playlists().setEpgSynced(playlistId, System.currentTimeMillis(), playlist.epgGen)
            if (lastError != null && urls.isNotEmpty()) throw Exception("TV guide failed: ${lastError.message}")
        }
    }

    companion object {
        private const val TAG = "SyncManager"
        const val CATALOG_MAX_AGE_MS = 24 * 3600_000L
        const val EPG_MAX_AGE_MS = 12 * 3600_000L
    }
}
