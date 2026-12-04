package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.CategoryEntity
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.EpisodeEntity
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity

/** Everything the player needs to open a stream. */
data class PlayableStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** "hls", "dash", "ts", "progressive" or null to sniff from the URL. */
    val format: String? = null,
    val isLive: Boolean = true,
)

data class AccountInfo(
    val status: String? = null,
    val expires: String? = null,
    val maxConnections: Int? = null,
    val activeConnections: Int? = null,
    val message: String? = null,
    val username: String? = null,
    /** Expiry as epoch seconds (null = unknown or unlimited). */
    val expiresAt: Long? = null,
    val createdAt: Long? = null,
    val isTrial: Boolean? = null,
    /** Stream formats the account may use (ts, m3u8, rtmp). */
    val formats: List<String> = emptyList(),
    val serverTimezone: String? = null,
)

/** Receives catalog data in batches while a provider syncs. */
interface CatalogSink {
    suspend fun categories(type: ContentType, items: List<CategoryEntity>)
    suspend fun channels(batch: List<ChannelEntity>)
    suspend fun vods(batch: List<VodEntity>)
    suspend fun series(batch: List<SeriesEntity>)
    suspend fun episodes(batch: List<EpisodeEntity>)
}

/** Receives programmes keyed by the channel's key (already matched by the provider). */
interface EpgSink {
    suspend fun programmes(batch: List<ProgrammeEntity>)
}

data class CatalogResult(
    /** EPG URL advertised by the provider (M3U url-tvg, Xtream xmltv.php). */
    val epgUrl: String? = null,
)

data class Page<T>(val items: List<T>, val hasMore: Boolean)

data class VodDetails(
    val plot: String? = null,
    val backdrop: String? = null,
    val poster: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val durationSec: Int? = null,
    /** Where [rating] came from when it isn't the provider's own ("TMDB", "TVmaze"). */
    val source: String? = null,
    /** Cast with photos, from TMDB or TVmaze (providers only give a list of names, in [cast]). */
    val people: List<CastMember> = emptyList(),
)

/** One actor: [character] is who they play; [photo] a headshot URL. */
data class CastMember(val name: String, val character: String? = null, val photo: String? = null)

data class SeriesDetails(
    val info: VodDetails,
    val episodes: List<EpisodeEntity>,
)

interface ProviderClient {
    val playlist: PlaylistEntity

    /** Stalker has no cheap "list everything" for VOD, so it pages from the network. */
    val vodIsPaged: Boolean get() = false

    suspend fun login(): AccountInfo

    /** Pushes categories, channels and (unless [vodIsPaged]) movies and series into [sink]. */
    suspend fun syncCatalog(sink: CatalogSink, gen: Int): CatalogResult

    /** XMLTV URL the provider exposes (Xtream xmltv.php). Comma-separated lists are allowed. */
    val defaultEpgUrl: String? get() = null

    /** Headers to send when fetching EPG and logos. */
    val requestHeaders: Map<String, String> get() = emptyMap()

    /**
     * Built-in (non-XMLTV) guide, e.g. Stalker get_epg_info. Pushes programmes for [channels] into [sink].
     * Returns false if the provider has no such guide.
     */
    suspend fun syncEpg(channels: List<ChannelEntity>, sink: EpgSink, gen: Int, pastDays: Int, futureDays: Int): Boolean =
        false

    /** Small now/next fallback for a single channel when the bulk EPG has nothing. */
    suspend fun shortEpg(channel: ChannelEntity, gen: Int): List<ProgrammeEntity> = emptyList()

    /** Past programmes for one channel and day, for providers whose bulk guide is future-only (Stalker). */
    suspend fun archiveEpg(channel: ChannelEntity, day: java.time.LocalDate, gen: Int): List<ProgrammeEntity> = emptyList()

    /** Network paging for [vodIsPaged] providers. [page] starts at 1; null [categoryId] = all. */
    suspend fun vodPage(categoryId: String?, page: Int, search: String?): Page<VodEntity> = Page(emptyList(), false)

    suspend fun seriesPage(categoryId: String?, page: Int, search: String?): Page<SeriesEntity> = Page(emptyList(), false)

    suspend fun vodDetails(vod: VodEntity): VodDetails? = null

    suspend fun seriesDetails(series: SeriesEntity, gen: Int): SeriesDetails

    suspend fun resolveLive(channel: ChannelEntity): PlayableStream

    /** Returns null when the channel has no archive for [programme]. */
    suspend fun resolveCatchup(channel: ChannelEntity, programme: ProgrammeEntity, offsetSec: Long = 0): PlayableStream?

    suspend fun resolveVod(vod: VodEntity): PlayableStream

    suspend fun resolveEpisode(series: SeriesEntity, episode: EpisodeEntity): PlayableStream

    /** Called periodically while live TV plays (Stalker watchdog). */
    suspend fun keepAlive() {}

    /** Seconds between [keepAlive] calls, or 0 to disable. */
    val keepAliveIntervalSec: Int get() = 0
}

/** Matches adult/XXX categories so they can be locked by default. */
private val ADULT_REGEX = Regex("""(?i)\b(adult|adults|xxx|18\+|\+18|porn|erotic|for adults)\b|\bxxx""")

fun isAdultName(name: String): Boolean = ADULT_REGEX.containsMatchIn(name)
