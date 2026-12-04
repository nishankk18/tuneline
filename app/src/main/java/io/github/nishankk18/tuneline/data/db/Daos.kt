package io.github.nishankk18.tuneline.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlist ORDER BY createdAt")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist ORDER BY createdAt")
    suspend fun all(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist WHERE id = :id")
    fun observe(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlist WHERE id = :id")
    suspend fun get(id: Long): PlaylistEntity?

    @Insert
    suspend fun insert(p: PlaylistEntity): Long

    @Update
    suspend fun update(p: PlaylistEntity)

    @Delete
    suspend fun delete(p: PlaylistEntity)

    @Query("UPDATE playlist SET lastChannelKey = :key, lastGroupId = :group WHERE id = :id")
    suspend fun setLastChannel(id: Long, key: String, group: String?)

    @Query("UPDATE playlist SET lastCatalogSync = :ts, expiresText = :expires WHERE id = :id")
    suspend fun setCatalogSynced(id: Long, ts: Long, expires: String?)

    @Query("UPDATE playlist SET lastEpgSync = :ts, epgGen = :gen WHERE id = :id")
    suspend fun setEpgSynced(id: Long, ts: Long, gen: Int)
}

data class CategoryWithFlags(
    @Embedded val category: CategoryEntity,
    val flagLocked: Boolean?,
    val hidden: Boolean,
) {
    val locked: Boolean get() = flagLocked ?: category.adult
}

@Dao
interface CategoryDao {
    @Upsert
    suspend fun upsert(items: List<CategoryEntity>)

    @Query(
        """SELECT c.*, f.locked AS flagLocked, COALESCE(f.hidden, 0) AS hidden FROM category c
           LEFT JOIN category_flag f ON f.playlistId = c.playlistId AND f.type = c.type AND f.categoryId = c.id
           WHERE c.playlistId = :playlistId AND c.type = :type ORDER BY c.sort"""
    )
    fun observe(playlistId: Long, type: ContentType): Flow<List<CategoryWithFlags>>

    @Query("DELETE FROM category WHERE playlistId = :playlistId AND type = :type AND syncGen != :gen")
    suspend fun deleteStale(playlistId: Long, type: ContentType, gen: Int)

    @Query("DELETE FROM category WHERE playlistId = :playlistId")
    suspend fun deleteAll(playlistId: Long)

    @Upsert
    suspend fun upsertFlag(flag: CategoryFlagEntity)

    @Query("SELECT * FROM category_flag WHERE playlistId = :playlistId AND type = :type AND categoryId = :categoryId")
    suspend fun flag(playlistId: Long, type: ContentType, categoryId: String): CategoryFlagEntity?
}

@Dao
interface ChannelDao {
    @Upsert
    suspend fun upsert(items: List<ChannelEntity>)

    @Query("DELETE FROM channel WHERE playlistId = :playlistId AND syncGen != :gen")
    suspend fun deleteStale(playlistId: Long, gen: Int)

    @Query("DELETE FROM channel WHERE playlistId = :playlistId")
    suspend fun deleteAll(playlistId: Long)

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId ORDER BY sort")
    fun observeAll(playlistId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId ORDER BY sort")
    suspend fun all(playlistId: Long): List<ChannelEntity>

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId AND `key` = :key")
    suspend fun get(playlistId: Long, key: String): ChannelEntity?

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId AND number = :number LIMIT 1")
    suspend fun byNumber(playlistId: Long, number: Int): ChannelEntity?

    @Query(
        """SELECT c.* FROM channel c JOIN favorite f ON f.playlistId = c.playlistId AND f.itemKey = c.`key` AND f.type = 'LIVE'
           WHERE c.playlistId = :playlistId ORDER BY f.addedAt"""
    )
    fun observeFavorites(playlistId: Long): Flow<List<ChannelEntity>>

    @Query(
        """SELECT c.* FROM channel c JOIN recent r ON r.playlistId = c.playlistId AND r.channelKey = c.`key`
           WHERE c.playlistId = :playlistId ORDER BY r.watchedAt DESC LIMIT 50"""
    )
    fun observeRecents(playlistId: Long): Flow<List<ChannelEntity>>

    /** [pattern]/[prefix] come from SearchPattern; names that start with the query sort first. */
    @Query(
        """SELECT * FROM channel WHERE playlistId = :playlistId AND name LIKE :pattern
           ORDER BY CASE WHEN name LIKE :prefix THEN 0 ELSE 1 END, sort LIMIT :limit"""
    )
    suspend fun search(playlistId: Long, pattern: String, prefix: String, limit: Int): List<ChannelEntity>

    @Query("SELECT COUNT(*) FROM channel WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId ORDER BY sort LIMIT 1")
    suspend fun first(playlistId: Long): ChannelEntity?
}

/** Slim projection for the guide grid and channel list (no description). */
data class ProgrammeSlim(
    val rowId: Long,
    val channelKey: String,
    val start: Long,
    val end: Long,
    val title: String,
    val archived: Boolean,
)

@Dao
interface ProgrammeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ProgrammeEntity>)

    @Query(
        """SELECT rowId, channelKey, start, `end`, title, archived FROM programme
           WHERE playlistId = :playlistId AND gen = :gen AND channelKey IN (:keys)
             AND start >= :from - 86400 AND start < :to AND `end` > :from
           ORDER BY channelKey, start"""
    )
    suspend fun window(playlistId: Long, gen: Int, keys: List<String>, from: Long, to: Long): List<ProgrammeSlim>

    @Query(
        """SELECT rowId, channelKey, start, `end`, title, archived FROM programme
           WHERE playlistId = :playlistId AND gen = :gen AND channelKey IN (:keys)
             AND start >= :now - 86400 AND start <= :now AND `end` > :now"""
    )
    suspend fun nowPlaying(playlistId: Long, gen: Int, keys: List<String>, now: Long): List<ProgrammeSlim>

    @Query(
        """SELECT * FROM programme WHERE playlistId = :playlistId AND gen = :gen AND channelKey = :key
             AND start >= :from - 86400 AND start < :to AND `end` > :from ORDER BY start"""
    )
    suspend fun forChannel(playlistId: Long, gen: Int, key: String, from: Long, to: Long): List<ProgrammeEntity>

    @Query("SELECT * FROM programme WHERE rowId = :rowId")
    suspend fun get(rowId: Long): ProgrammeEntity?

    @Query("SELECT COUNT(*) FROM programme WHERE playlistId = :playlistId AND gen = :gen AND channelKey = :key AND `end` > :now")
    suspend fun upcomingCount(playlistId: Long, gen: Int, key: String, now: Long): Int

    @Query("DELETE FROM programme WHERE playlistId = :playlistId AND gen != :gen")
    suspend fun deleteOtherGens(playlistId: Long, gen: Int)

    @Query("DELETE FROM programme WHERE playlistId = :playlistId AND gen = :gen")
    suspend fun deleteGen(playlistId: Long, gen: Int)

    @Query("DELETE FROM programme WHERE playlistId = :playlistId")
    suspend fun deleteAll(playlistId: Long)

    @Query("DELETE FROM programme WHERE `end` < :before")
    suspend fun deleteEndedBefore(before: Long)

    @Query("SELECT * FROM channel_guide WHERE playlistId = :playlistId")
    suspend fun guideMap(playlistId: Long): List<ChannelGuideEntity>

    @Query(
        """SELECT c.name AS name, COUNT(*) AS channels FROM channel ch
           JOIN channel_guide g ON g.playlistId = ch.playlistId AND g.channelKey = ch.`key`
           JOIN category c ON c.playlistId = ch.playlistId AND c.type = 'LIVE' AND c.id = ch.categoryId
           WHERE ch.playlistId = :playlistId GROUP BY c.name ORDER BY channels DESC LIMIT 12"""
    )
    suspend fun guideCoverage(playlistId: Long): List<GroupCount>

    @Query("DELETE FROM channel_guide WHERE playlistId = :playlistId")
    suspend fun clearGuideMap(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGuideMap(items: List<ChannelGuideEntity>)
}

@Dao
interface VodDao {
    @Upsert
    suspend fun upsert(items: List<VodEntity>)

    /** Adds rows that aren't stored yet and leaves existing ones (and their sync generation) alone. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(items: List<VodEntity>)

    @Query("DELETE FROM vod WHERE playlistId = :playlistId AND syncGen != :gen")
    suspend fun deleteStale(playlistId: Long, gen: Int)

    @Query("DELETE FROM vod WHERE playlistId = :playlistId")
    suspend fun deleteAll(playlistId: Long)

    @Query("SELECT * FROM vod WHERE playlistId = :playlistId AND categoryId = :categoryId ORDER BY sort")
    fun pageByCategory(playlistId: Long, categoryId: String): PagingSource<Int, VodEntity>

    /** Several categories as one list, newest first (a grouped language such as "English"). */
    @Query("SELECT * FROM vod WHERE playlistId = :playlistId AND categoryId IN (:categoryIds) ORDER BY added DESC, sort")
    fun pageByCategories(playlistId: Long, categoryIds: List<String>): PagingSource<Int, VodEntity>

    @Query("SELECT * FROM vod WHERE playlistId = :playlistId ORDER BY added DESC, sort")
    fun pageRecent(playlistId: Long): PagingSource<Int, VodEntity>

    @Query(
        """SELECT v.* FROM vod v JOIN favorite f ON f.playlistId = v.playlistId AND f.itemKey = v.id AND f.type = 'VOD'
           WHERE v.playlistId = :playlistId ORDER BY f.addedAt DESC"""
    )
    fun pageFavorites(playlistId: Long): PagingSource<Int, VodEntity>

    @Query(
        """SELECT v.* FROM vod v JOIN watch_later w ON w.playlistId = v.playlistId AND w.itemKey = v.id AND w.type = 'VOD'
           WHERE v.playlistId = :playlistId ORDER BY w.addedAt DESC"""
    )
    fun pageWatchLater(playlistId: Long): PagingSource<Int, VodEntity>

    @Query("SELECT * FROM vod WHERE playlistId = :playlistId AND id = :id")
    suspend fun get(playlistId: Long, id: String): VodEntity?

    @Query(
        """SELECT * FROM vod WHERE playlistId = :playlistId AND name LIKE :pattern
           ORDER BY CASE WHEN name LIKE :prefix THEN 0 ELSE 1 END, added DESC LIMIT :limit"""
    )
    suspend fun search(playlistId: Long, pattern: String, prefix: String, limit: Int): List<VodEntity>

    @Query("SELECT COUNT(*) FROM vod WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int

    /** Newest movie, e.g. as a sample file for the speed test. */
    @Query("SELECT * FROM vod WHERE playlistId = :playlistId ORDER BY added DESC LIMIT 1")
    suspend fun latest(playlistId: Long): VodEntity?

    @Query("SELECT id, name, year FROM vod WHERE playlistId = :playlistId")
    suspend fun titles(playlistId: Long): List<CatalogTitle>

    @Query("SELECT * FROM vod WHERE playlistId = :playlistId AND categoryId IN (:categoryIds) ORDER BY RANDOM() LIMIT :limit")
    suspend fun randomIn(playlistId: Long, categoryIds: List<String>, limit: Int): List<VodEntity>
}

@Dao
interface SeriesDao {
    @Upsert
    suspend fun upsert(items: List<SeriesEntity>)

    /** Adds rows that aren't stored yet and leaves existing ones (and their sync generation) alone. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(items: List<SeriesEntity>)

    @Query("DELETE FROM series WHERE playlistId = :playlistId AND syncGen != :gen")
    suspend fun deleteStale(playlistId: Long, gen: Int)

    @Query("DELETE FROM series WHERE playlistId = :playlistId")
    suspend fun deleteAll(playlistId: Long)

    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND categoryId = :categoryId ORDER BY sort")
    fun pageByCategory(playlistId: Long, categoryId: String): PagingSource<Int, SeriesEntity>

    /** Several categories as one list, newest first (a grouped language such as "English"). */
    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND categoryId IN (:categoryIds) ORDER BY added DESC, sort")
    fun pageByCategories(playlistId: Long, categoryIds: List<String>): PagingSource<Int, SeriesEntity>

    @Query("SELECT * FROM series WHERE playlistId = :playlistId ORDER BY added DESC, sort")
    fun pageRecent(playlistId: Long): PagingSource<Int, SeriesEntity>

    @Query(
        """SELECT s.* FROM series s JOIN favorite f ON f.playlistId = s.playlistId AND f.itemKey = s.id AND f.type = 'SERIES'
           WHERE s.playlistId = :playlistId ORDER BY f.addedAt DESC"""
    )
    fun pageFavorites(playlistId: Long): PagingSource<Int, SeriesEntity>

    @Query(
        """SELECT s.* FROM series s JOIN watch_later w ON w.playlistId = s.playlistId AND w.itemKey = s.id AND w.type = 'SERIES'
           WHERE s.playlistId = :playlistId ORDER BY w.addedAt DESC"""
    )
    fun pageWatchLater(playlistId: Long): PagingSource<Int, SeriesEntity>

    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND id = :id")
    suspend fun get(playlistId: Long, id: String): SeriesEntity?

    @Query(
        """SELECT * FROM series WHERE playlistId = :playlistId AND name LIKE :pattern
           ORDER BY CASE WHEN name LIKE :prefix THEN 0 ELSE 1 END, added DESC LIMIT :limit"""
    )
    suspend fun search(playlistId: Long, pattern: String, prefix: String, limit: Int): List<SeriesEntity>

    @Query("SELECT COUNT(*) FROM series WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int

    @Query("SELECT id, name, year FROM series WHERE playlistId = :playlistId")
    suspend fun titles(playlistId: Long): List<CatalogTitle>

    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND categoryId IN (:categoryIds) ORDER BY RANDOM() LIMIT :limit")
    suspend fun randomIn(playlistId: Long, categoryIds: List<String>, limit: Int): List<SeriesEntity>

    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND id IN (:ids)")
    suspend fun getMany(playlistId: Long, ids: List<String>): List<SeriesEntity>

    /** Episodes known per series (saved when a series page is opened), for "Watched" tags. */
    @Query("SELECT seriesId, COUNT(*) AS episodes FROM episode WHERE playlistId = :playlistId GROUP BY seriesId")
    fun observeEpisodeCounts(playlistId: Long): Flow<List<EpisodeCount>>

    @Upsert
    suspend fun upsertEpisodes(items: List<EpisodeEntity>)

    @Query("SELECT * FROM episode WHERE playlistId = :playlistId AND seriesId = :seriesId ORDER BY season, episode")
    suspend fun episodes(playlistId: Long, seriesId: String): List<EpisodeEntity>

    @Query("DELETE FROM episode WHERE playlistId = :playlistId AND syncGen != :gen")
    suspend fun deleteStaleEpisodes(playlistId: Long, gen: Int)

    @Query("DELETE FROM episode WHERE playlistId = :playlistId AND seriesId = :seriesId")
    suspend fun deleteEpisodes(playlistId: Long, seriesId: String)

    @Query("DELETE FROM episode WHERE playlistId = :playlistId")
    suspend fun deleteAllEpisodes(playlistId: Long)
}

@Dao
interface UserDao {
    @Upsert
    suspend fun addFavorite(f: FavoriteEntity)

    @Query("DELETE FROM favorite WHERE playlistId = :playlistId AND type = :type AND itemKey = :key")
    suspend fun removeFavorite(playlistId: Long, type: ContentType, key: String)

    @Query("SELECT itemKey FROM favorite WHERE playlistId = :playlistId AND type = :type")
    fun observeFavoriteKeys(playlistId: Long, type: ContentType): Flow<List<String>>

    @Query("SELECT COUNT(*) > 0 FROM favorite WHERE playlistId = :playlistId AND type = :type AND itemKey = :key")
    suspend fun isFavorite(playlistId: Long, type: ContentType, key: String): Boolean

    @Upsert
    suspend fun addWatchLater(w: WatchLaterEntity)

    @Query("DELETE FROM watch_later WHERE playlistId = :playlistId AND type = :type AND itemKey = :key")
    suspend fun removeWatchLater(playlistId: Long, type: ContentType, key: String)

    @Query("SELECT itemKey FROM watch_later WHERE playlistId = :playlistId AND type = :type")
    fun observeWatchLaterKeys(playlistId: Long, type: ContentType): Flow<List<String>>

    @Query("SELECT COUNT(*) > 0 FROM watch_later WHERE playlistId = :playlistId AND type = :type AND itemKey = :key")
    suspend fun isWatchLater(playlistId: Long, type: ContentType, key: String): Boolean

    @Query("DELETE FROM watch_later WHERE playlistId = :playlistId")
    suspend fun deleteWatchLater(playlistId: Long)

    @Upsert
    suspend fun addRecent(r: RecentEntity)

    @Query(
        """DELETE FROM recent WHERE playlistId = :playlistId AND channelKey NOT IN
           (SELECT channelKey FROM recent WHERE playlistId = :playlistId ORDER BY watchedAt DESC LIMIT 50)"""
    )
    suspend fun trimRecents(playlistId: Long)

    @Upsert
    suspend fun saveProgress(p: ProgressEntity)

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND type = :type AND itemKey = :key")
    suspend fun progress(playlistId: Long, type: ContentType, key: String): ProgressEntity?

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND type = :type AND itemKey LIKE :prefix || '%' ORDER BY updatedAt DESC")
    suspend fun progressForPrefix(playlistId: Long, type: ContentType, prefix: String): List<ProgressEntity>

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND type = :type")
    fun observeProgress(playlistId: Long, type: ContentType): Flow<List<ProgressEntity>>

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND type = :type")
    suspend fun progressList(playlistId: Long, type: ContentType): List<ProgressEntity>


    @Query("DELETE FROM progress WHERE playlistId = :playlistId AND type = :type AND itemKey = :key")
    suspend fun clearProgress(playlistId: Long, type: ContentType, key: String)

    @Query("DELETE FROM progress WHERE playlistId = :playlistId AND type = :type AND itemKey LIKE :prefix || '%'")
    suspend fun clearProgressPrefix(playlistId: Long, type: ContentType, prefix: String)

    @Query("DELETE FROM favorite WHERE playlistId = :playlistId")
    suspend fun deleteFavorites(playlistId: Long)

    @Query("DELETE FROM recent WHERE playlistId = :playlistId")
    suspend fun deleteRecents(playlistId: Long)

    @Query("DELETE FROM progress WHERE playlistId = :playlistId")
    suspend fun deleteProgress(playlistId: Long)

    @Query("DELETE FROM category_flag WHERE playlistId = :playlistId")
    suspend fun deleteFlags(playlistId: Long)
}

@Dao
interface StatsDao {
    @Query(
        """UPDATE watch_time SET seconds = seconds + :seconds, title = :title
           WHERE day = :day AND hour = :hour AND playlistId = :playlistId AND type = :type AND itemKey = :itemKey"""
    )
    suspend fun addTo(day: String, hour: Int, playlistId: Long, type: ContentType, itemKey: String, title: String, seconds: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: WatchTimeEntity)

    @Query("SELECT COALESCE(SUM(seconds), 0) FROM watch_time WHERE day >= :from")
    suspend fun total(from: String): Long

    @Query("SELECT type, SUM(seconds) AS seconds FROM watch_time WHERE day >= :from GROUP BY type")
    suspend fun byType(from: String): List<TypeSeconds>

    @Query("SELECT day, SUM(seconds) AS seconds FROM watch_time WHERE day >= :from GROUP BY day")
    suspend fun byDay(from: String): List<DaySeconds>

    @Query("SELECT hour, SUM(seconds) AS seconds FROM watch_time WHERE day >= :from GROUP BY hour")
    suspend fun byHour(from: String): List<HourSeconds>

    @Query(
        """SELECT playlistId, type, itemKey, MAX(title) AS title, SUM(seconds) AS seconds FROM watch_time
           WHERE day >= :from AND type = :type GROUP BY playlistId, itemKey ORDER BY seconds DESC LIMIT :limit"""
    )
    suspend fun top(from: String, type: ContentType, limit: Int): List<TopItem>

    @Query("SELECT COUNT(DISTINCT day) FROM watch_time WHERE day >= :from")
    suspend fun activeDays(from: String): Int

    /** Movies or episodes watched to 95%+ whose progress was last saved at or after [fromMs]. */
    @Query("SELECT COUNT(*) FROM progress WHERE type = :type AND durationMs > 0 AND positionMs >= durationMs * 0.95 AND updatedAt >= :fromMs")
    suspend fun finished(type: ContentType, fromMs: Long): Int

    @Query("DELETE FROM watch_time")
    suspend fun clear()

    /**
     * This playlist's channels by watch time over the last 30 days (the Live TV "Most watched"
     * group). The window is worked out in SQL so it moves with the date while the app stays open.
     */
    @Query(
        """SELECT c.* FROM channel c JOIN
             (SELECT itemKey, SUM(seconds) AS s FROM watch_time
              WHERE playlistId = :playlistId AND type = 'LIVE' AND day >= date('now', 'localtime', '-29 days') GROUP BY itemKey) w
             ON w.itemKey = c.`key`
           WHERE c.playlistId = :playlistId ORDER BY w.s DESC LIMIT :limit"""
    )
    fun observeMostWatched(playlistId: Long, limit: Int): Flow<List<ChannelEntity>>
}
