package io.github.nishankk18.tuneline.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class PlaylistType { STALKER, XTREAM, M3U }

enum class ContentType { LIVE, VOD, SERIES }

/**
 * A saved provider account. Credentials stay in app-private storage (allowBackup=false);
 * this is a personal device app, so they are not additionally encrypted.
 */
@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: PlaylistType,
    /** Portal URL (Stalker), server base URL (Xtream) or playlist URL (M3U). */
    val url: String,
    val username: String = "",
    val password: String = "",
    val mac: String = "",
    /** Optional XMLTV URL that overrides the provider's own EPG. */
    val epgUrl: String = "",
    /** EPG URL found in the playlist itself (M3U url-tvg); used when [epgUrl] is blank. */
    val detectedEpgUrl: String = "",
    /** Optional User-Agent override for API and stream requests. */
    val userAgent: String = "",
    // Stalker identity overrides (blank = derive from MAC).
    val serial: String = "",
    val deviceId: String = "",
    val deviceId2: String = "",
    val signature: String = "",
    /** Minutes added to EPG times, for providers whose guide is offset. */
    val epgShiftMinutes: Int = 0,
    /** Xtream live container: "ts" or "m3u8". */
    val liveFormat: String = "ts",
    val lastChannelKey: String? = null,
    val lastGroupId: String? = null,
    val expiresText: String? = null,
    val lastCatalogSync: Long = 0,
    val lastEpgSync: Long = 0,
    /** Generation of programmes currently visible; EPG refresh writes gen+1 then swaps. */
    val epgGen: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "category",
    primaryKeys = ["playlistId", "type", "id"],
)
data class CategoryEntity(
    val playlistId: Long,
    val type: ContentType,
    val id: String,
    val name: String,
    val sort: Int,
    val adult: Boolean = false,
    val syncGen: Int = 0,
)

@Entity(
    tableName = "channel",
    primaryKeys = ["playlistId", "key"],
    indices = [
        Index(value = ["playlistId", "categoryId", "sort"]),
        Index(value = ["playlistId", "sort"]),
        Index(value = ["playlistId", "number"]),
    ],
)
data class ChannelEntity(
    val playlistId: Long,
    /** Stable key that survives resyncs (provider id, or a hash for M3U). */
    val key: String,
    val categoryId: String,
    val number: Int,
    val name: String,
    val logo: String?,
    /** XMLTV channel id (tvg-id / epg_channel_id / xmltv_id). */
    val epgId: String?,
    /** What the provider needs to play it: URL (M3U), stream id (Xtream) or cmd (Stalker). */
    val streamRef: String,
    /** Provider-side channel id (Stalker ch_id, Xtream stream_id). */
    val extId: String? = null,
    /** M3U catch-up mode (default/append/shift/flussonic/xc), or "provider" for Stalker/Xtream archive. */
    val catchupType: String? = null,
    val catchupSource: String? = null,
    val archiveDays: Int = 0,
    /** Extra request headers as "Name: value" lines (from #EXTVLCOPT / pipe syntax). */
    val headers: String? = null,
    val sort: Int,
    val adult: Boolean = false,
    val syncGen: Int = 0,
)

@Entity(
    tableName = "programme",
    indices = [Index(value = ["playlistId", "channelKey", "start"])],
)
data class ProgrammeEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val playlistId: Long,
    val channelKey: String,
    /** UTC epoch seconds. */
    val start: Long,
    val end: Long,
    val title: String,
    val description: String? = null,
    /** Provider programme id (Stalker uses it for catch-up). */
    val extId: String? = null,
    /** Provider explicitly marked this programme as archived (Stalker mark_archive). */
    val archived: Boolean = false,
    val gen: Int = 0,
)

/**
 * Which stored guide a channel uses. XMLTV guides are stored once per XMLTV channel id
 * (key "x:<id>") and shared by every playlist channel matched to it (HD/FHD/SD copies),
 * instead of being duplicated per channel.
 */
@Entity(tableName = "channel_guide", primaryKeys = ["playlistId", "channelKey"])
data class ChannelGuideEntity(
    val playlistId: Long,
    val channelKey: String,
    val guideKey: String,
)

@Entity(
    tableName = "vod",
    primaryKeys = ["playlistId", "id"],
    indices = [
        Index(value = ["playlistId", "categoryId", "sort"]),
        Index(value = ["playlistId", "added"]),
    ],
)
data class VodEntity(
    val playlistId: Long,
    val id: String,
    val categoryId: String,
    val name: String,
    val poster: String?,
    val rating: String? = null,
    val year: String? = null,
    val added: Long = 0,
    val streamRef: String,
    val container: String? = null,
    val plot: String? = null,
    val sort: Int = 0,
    val adult: Boolean = false,
    val syncGen: Int = 0,
    /** Wide artwork for the spotlight background, when the provider's list includes it. */
    val backdrop: String? = null,
    val genre: String? = null,
)

@Entity(
    tableName = "series",
    primaryKeys = ["playlistId", "id"],
    indices = [
        Index(value = ["playlistId", "categoryId", "sort"]),
        Index(value = ["playlistId", "added"]),
    ],
)
data class SeriesEntity(
    val playlistId: Long,
    val id: String,
    val categoryId: String,
    val name: String,
    val poster: String?,
    val rating: String? = null,
    val year: String? = null,
    val plot: String? = null,
    val added: Long = 0,
    /** Stalker: the series cmd; others unused. */
    val streamRef: String? = null,
    val sort: Int = 0,
    val adult: Boolean = false,
    val syncGen: Int = 0,
    /** Wide artwork for the spotlight background, when the provider's list includes it. */
    val backdrop: String? = null,
    val genre: String? = null,
)

@Entity(
    tableName = "episode",
    primaryKeys = ["playlistId", "seriesId", "id"],
    indices = [Index(value = ["playlistId", "seriesId", "season", "episode"])],
)
data class EpisodeEntity(
    val playlistId: Long,
    val seriesId: String,
    val id: String,
    val season: Int,
    val episode: Int,
    val title: String,
    val streamRef: String,
    val container: String? = null,
    val poster: String? = null,
    val plot: String? = null,
    val durationSec: Int = 0,
    val syncGen: Int = 0,
)

// ---- User data: keyed by stable provider ids, never deleted by a resync. ----

@Entity(tableName = "favorite", primaryKeys = ["playlistId", "type", "itemKey"])
data class FavoriteEntity(
    val playlistId: Long,
    val type: ContentType,
    val itemKey: String,
    val addedAt: Long = System.currentTimeMillis(),
)

/**
 * Watch time for the stats page: seconds actually playing, per local day and hour, per channel,
 * movie or series (episodes count toward their series, catch-up toward its channel). Stays on the TV.
 */
@Entity(
    tableName = "watch_time",
    primaryKeys = ["day", "hour", "playlistId", "type", "itemKey"],
    indices = [Index(value = ["playlistId", "type", "itemKey"])],
)
data class WatchTimeEntity(
    /** yyyy-MM-dd in local time. */
    val day: String,
    /** 0–23, local time. */
    val hour: Int,
    val playlistId: Long,
    val type: ContentType,
    val itemKey: String,
    val title: String,
    val seconds: Long,
)

/** Query results for the stats page. */
data class TypeSeconds(val type: ContentType, val seconds: Long)
data class DaySeconds(val day: String, val seconds: Long)
data class HourSeconds(val hour: Int, val seconds: Long)
data class TopItem(val playlistId: Long, val type: ContentType, val itemKey: String, val title: String, val seconds: Long)

/** Movies and series saved for later (hold OK on a poster for 3 seconds). */
@Entity(tableName = "watch_later", primaryKeys = ["playlistId", "type", "itemKey"])
data class WatchLaterEntity(
    val playlistId: Long,
    val type: ContentType,
    val itemKey: String,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recent", primaryKeys = ["playlistId", "channelKey"])
data class RecentEntity(
    val playlistId: Long,
    val channelKey: String,
    val watchedAt: Long = System.currentTimeMillis(),
)

/** Resume position for a movie or an episode. [itemKey] is vod id or "seriesId/episodeId". */
@Entity(tableName = "progress", primaryKeys = ["playlistId", "type", "itemKey"])
data class ProgressEntity(
    val playlistId: Long,
    val type: ContentType,
    val itemKey: String,
    val title: String,
    val poster: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "category_flag", primaryKeys = ["playlistId", "type", "categoryId"])
data class CategoryFlagEntity(
    val playlistId: Long,
    val type: ContentType,
    val categoryId: String,
    val locked: Boolean? = null,
    val hidden: Boolean = false,
)

/** Query result: how many episodes are saved for a series. */
data class EpisodeCount(val seriesId: String, val episodes: Int)

/** Query result: just enough of a movie/series row to match it by title. */
data class CatalogTitle(val id: String, val name: String, val year: String?)

/** Query result: channels with a guide in one group. */
data class GroupCount(val name: String, val channels: Int)
