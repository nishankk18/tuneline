package io.github.nishankk18.tuneline.data.repo

import android.os.SystemClock
import androidx.room.withTransaction
import io.github.nishankk18.tuneline.data.db.AppDatabase
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.TopItem
import io.github.nishankk18.tuneline.data.db.WatchTimeEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** What a playback counts as in the stats: a channel, a movie, or a series (all its episodes). */
data class StatsTag(val playlistId: Long, val type: ContentType, val key: String, val title: String)

enum class StatsPeriod(val label: String, val days: Long?) { WEEK("7 days", 7), MONTH("30 days", 30), ALL("All time", null) }

data class StatsSnapshot(
    val today: Long,
    val week: Long,
    val month: Long,
    val all: Long,
    /** Seconds per day for the last 7 days, oldest first. */
    val last7: List<Pair<LocalDate, Long>>,
    val byType: Map<ContentType, Long>,
    /** Seconds per hour of day (0–23) over the period. */
    val byHour: List<Long>,
    val topChannels: List<TopItem>,
    val topMovies: List<TopItem>,
    val topSeries: List<TopItem>,
    val activeDays: Int,
    val moviesFinished: Int,
    val episodesFinished: Int,
)

/**
 * Counts watch time on this TV only. Sources (the main player, multi-view) report what they're
 * playing; time is credited every 30 seconds and whenever that changes, so a crash loses at most
 * half a minute. Paused, buffering and background time aren't counted.
 */
class WatchStats(private val db: AppDatabase, private val scope: CoroutineScope) {
    private val mutex = Mutex()
    /** Applies [set] calls one at a time, in the order they were made. */
    private val serial = Dispatchers.Default.limitedParallelism(1)
    private val sources = HashMap<String, StatsTag>()
    private var since = SystemClock.elapsedRealtime()

    fun start() {
        scope.launch {
            while (isActive) {
                delay(30_000)
                mutex.withLock { creditLocked() }
            }
        }
    }

    /** [source] is now playing [tag]; null when it stopped, paused or is buffering. */
    fun set(source: String, tag: StatsTag?) {
        scope.launch(serial) {
            mutex.withLock {
                creditLocked()
                if (tag == null) sources.remove(source) else sources[source] = tag
            }
        }
    }

    fun follow(source: String, playing: Flow<StatsTag?>) {
        scope.launch { playing.distinctUntilChanged().collect { set(source, it) } }
    }

    private suspend fun creditLocked() {
        val now = SystemClock.elapsedRealtime()
        val secs = (now - since) / 1000
        if (secs <= 0) return
        since += secs * 1000
        val active = sources.values.distinct()
        if (active.isEmpty()) return
        // Credits happen at least every 30 s while playing; anything much longer is a clock jump.
        val credit = secs.coerceAtMost(120)
        val at = ZonedDateTime.now()
        val day = at.toLocalDate().toString()
        db.withTransaction {
            active.forEach { t ->
                val updated = db.stats().addTo(day, at.hour, t.playlistId, t.type, t.key, t.title, credit)
                if (updated == 0) db.stats().insert(WatchTimeEntity(day, at.hour, t.playlistId, t.type, t.key, t.title, credit))
            }
        }
    }

    suspend fun snapshot(period: StatsPeriod): StatsSnapshot {
        mutex.withLock { creditLocked() }
        val today = LocalDate.now()
        fun from(days: Long?) = days?.let { today.minusDays(it - 1).toString() } ?: "0000-00-00"
        val p = from(period.days)
        val pMs = period.days?.let { today.minusDays(it - 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() } ?: 0L
        val dao = db.stats()
        val perDay = dao.byDay(from(7)).associate { it.day to it.seconds }
        val perHour = dao.byHour(p).associate { it.hour to it.seconds }
        return StatsSnapshot(
            today = dao.total(today.toString()),
            week = dao.total(from(7)),
            month = dao.total(from(30)),
            all = dao.total(from(null)),
            last7 = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { it to (perDay[it.toString()] ?: 0L) },
            byType = dao.byType(p).associate { it.type to it.seconds },
            byHour = (0..23).map { perHour[it] ?: 0L },
            topChannels = dao.top(p, ContentType.LIVE, 5),
            topMovies = dao.top(p, ContentType.VOD, 5),
            topSeries = dao.top(p, ContentType.SERIES, 5),
            activeDays = dao.activeDays(p),
            moviesFinished = dao.finished(ContentType.VOD, pMs),
            episodesFinished = dao.finished(ContentType.SERIES, pMs),
        )
    }

    suspend fun clear() = mutex.withLock {
        creditLocked()
        db.stats().clear()
    }

    /**
     * Channels of [playlistId] by watch time over the last 30 days. Re-ranked only when a channel
     * joins or leaves the list (or its details change after an update), not every time the counts
     * move: the guide and channel up/down follow the group by position.
     */
    fun mostWatched(playlistId: Long): Flow<List<ChannelEntity>> =
        db.stats().observeMostWatched(playlistId, 30).distinctUntilChanged { old, new -> old.toSet() == new.toSet() }

    companion object {
        /** "2h 15m", "45m", "under a minute". */
        fun format(seconds: Long): String {
            val m = seconds / 60
            return when {
                seconds < 60 -> if (seconds == 0L) "0m" else "under a minute"
                m < 60 -> "${m}m"
                m % 60 == 0L -> "${m / 60}h"
                else -> "${m / 60}h ${m % 60}m"
            }
        }
    }
}
