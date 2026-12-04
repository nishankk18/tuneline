package io.github.nishankk18.tuneline.provider.xtream

import io.github.nishankk18.tuneline.core.net.DEFAULT_USER_AGENT
import io.github.nishankk18.tuneline.core.net.HttpException
import io.github.nishankk18.tuneline.core.net.await
import io.github.nishankk18.tuneline.core.net.getString
import io.github.nishankk18.tuneline.core.net.redactedForLog
import io.github.nishankk18.tuneline.core.util.LenientJson
import io.github.nishankk18.tuneline.core.util.arr
import io.github.nishankk18.tuneline.core.util.bool
import io.github.nishankk18.tuneline.core.util.firstString
import io.github.nishankk18.tuneline.core.util.int
import io.github.nishankk18.tuneline.core.util.long
import io.github.nishankk18.tuneline.core.util.obj
import io.github.nishankk18.tuneline.core.util.str
import io.github.nishankk18.tuneline.data.db.CategoryEntity
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.EpisodeEntity
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.provider.AccountInfo
import io.github.nishankk18.tuneline.provider.CatalogResult
import io.github.nishankk18.tuneline.provider.CatalogSink
import io.github.nishankk18.tuneline.provider.PlayableStream
import io.github.nishankk18.tuneline.provider.ProviderClient
import io.github.nishankk18.tuneline.provider.SeriesDetails
import io.github.nishankk18.tuneline.provider.VodDetails
import io.github.nishankk18.tuneline.provider.isAdultName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeToSequence
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Normalised Xtream server address and credentials. */
data class XtreamCredentials(val base: String, val username: String, val password: String) {
    companion object {
        /**
         * Accepts "http://host:port", "http://host:port/player_api.php" or a full
         * "get.php?username=..&password=.." M3U link (credentials are lifted from it).
         */
        fun from(url: String, user: String, pass: String): XtreamCredentials {
            val trimmed = url.trim().let { if (it.startsWith("http", true)) it else "http://$it" }
            val parsed = runCatching { trimmed.toHttpUrl() }.getOrNull()
            val u = user.ifBlank { parsed?.queryParameter("username").orEmpty() }
            val p = pass.ifBlank { parsed?.queryParameter("password").orEmpty() }
            val base = parsed?.let { "${it.scheme}://${it.host}${portSuffix(it)}" } ?: trimmed.trimEnd('/')
            return XtreamCredentials(base, u, p)
        }

        private fun portSuffix(u: HttpUrl): String =
            if ((u.scheme == "http" && u.port == 80) || (u.scheme == "https" && u.port == 443)) "" else ":${u.port}"
    }
}

@OptIn(ExperimentalSerializationApi::class)
class XtreamClient(
    override val playlist: PlaylistEntity,
    private val http: OkHttpClient,
) : ProviderClient {

    private val creds = XtreamCredentials.from(playlist.url, playlist.username, playlist.password)
    private val ua get() = playlist.userAgent.ifBlank { DEFAULT_USER_AGENT }

    /** Server timezone, used to format timeshift URLs. Learned from server_info at login. */
    @Volatile private var serverZone: ZoneId = ZoneId.systemDefault()
    @Volatile private var zoneKnown = false

    override val requestHeaders: Map<String, String> get() = mapOf("User-Agent" to ua)

    override val defaultEpgUrl: String
        get() = api("xmltv.php").toString()

    private fun api(path: String = "player_api.php", vararg params: Pair<String, String>): HttpUrl =
        "${creds.base}/$path".toHttpUrl().newBuilder()
            .addQueryParameter("username", creds.username)
            .addQueryParameter("password", creds.password)
            .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()

    private suspend fun getJson(vararg params: Pair<String, String>): JsonElement {
        val body = http.getString(api("player_api.php", *params).toString(), requestHeaders)
        return LenientJson.parseToJsonElement(body.ifBlank { "null" })
    }

    override suspend fun login(): AccountInfo {
        val root = getJson().obj() ?: error("Unexpected response from server")
        val user = root["user_info"].obj() ?: error("Login failed: no user_info")
        if (user.int("auth") == 0) error("Login failed: wrong username or password")
        root["server_info"].obj()?.let { learnZone(it) }
        val exp = user.long("exp_date")?.let {
            DateTimeFormatter.ofPattern("d MMM yyyy").format(Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()))
        }
        return AccountInfo(
            status = user.str("status"),
            expires = exp ?: "Unlimited",
            maxConnections = user.int("max_connections"),
            activeConnections = user.int("active_cons"),
            message = user.str("message"),
            username = user.str("username"),
            expiresAt = user.long("exp_date"),
            createdAt = user.long("created_at"),
            isTrial = user.str("is_trial")?.let { it == "1" || it.equals("true", true) },
            formats = user["allowed_output_formats"].arr().orEmpty().mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content },
            serverTimezone = root["server_info"].obj()?.str("timezone"),
        )
    }

    private fun learnZone(server: JsonObject) {
        val tz = server.str("timezone")
        val zone = tz?.let { runCatching { ZoneId.of(it) }.getOrNull() }
        if (zone != null) {
            serverZone = zone
        } else {
            // Derive the offset from the server's wall clock vs its epoch timestamp.
            val ts = server.long("timestamp_now")
            val local = server.str("time_now")?.let {
                runCatching { LocalDateTime.parse(it, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) }.getOrNull()
            }
            if (ts != null && local != null) {
                val diff = local.toEpochSecond(ZoneOffset.UTC) - ts
                val rounded = (Math.round(diff / 900.0) * 900).toInt()
                serverZone = ZoneOffset.ofTotalSeconds(rounded.coerceIn(-18 * 3600, 18 * 3600))
            }
        }
        zoneKnown = true
    }

    override suspend fun syncCatalog(sink: CatalogSink, gen: Int): CatalogResult = withContext(Dispatchers.IO) {
        val pid = playlist.id

        val liveCats = categories("get_live_categories", ContentType.LIVE, gen)
        sink.categories(ContentType.LIVE, liveCats)
        val adultLive = liveCats.filter { it.adult }.map { it.id }.toSet()
        var liveIndex = 0
        streamArray("get_live_streams", { sink.channels(it) }) { o ->
            val id = o.str("stream_id") ?: return@streamArray null
            ChannelEntity(
                playlistId = pid,
                key = id,
                categoryId = o.str("category_id") ?: "0",
                number = o.int("num") ?: (liveIndex + 1),
                name = o.str("name") ?: "Channel $id",
                logo = o.str("stream_icon"),
                epgId = o.str("epg_channel_id"),
                streamRef = id,
                extId = id,
                catchupType = if (o.bool("tv_archive")) "provider" else null,
                archiveDays = if (o.bool("tv_archive")) (o.int("tv_archive_duration") ?: 1) else 0,
                sort = liveIndex++,
                adult = (o.str("category_id") in adultLive) || o.bool("is_adult"),
                syncGen = gen,
            )
        }

        val vodCats = categories("get_vod_categories", ContentType.VOD, gen)
        sink.categories(ContentType.VOD, vodCats)
        val adultVod = vodCats.filter { it.adult }.map { it.id }.toSet()
        var vodIndex = 0
        streamArray("get_vod_streams", { sink.vods(it) }) { o ->
            val id = o.str("stream_id") ?: return@streamArray null
            VodEntity(
                playlistId = pid,
                id = id,
                categoryId = o.str("category_id") ?: "0",
                name = o.str("name") ?: "Movie $id",
                poster = o.str("stream_icon"),
                rating = o.str("rating")?.takeIf { it != "0" },
                year = o.str("year") ?: YEAR.find(o.str("name").orEmpty())?.groupValues?.get(1),
                added = o.long("added") ?: 0,
                streamRef = id,
                container = o.str("container_extension") ?: "mp4",
                sort = vodIndex++,
                adult = (o.str("category_id") in adultVod) || o.bool("is_adult"),
                syncGen = gen,
            )
        }

        val seriesCats = categories("get_series_categories", ContentType.SERIES, gen)
        sink.categories(ContentType.SERIES, seriesCats)
        val adultSeries = seriesCats.filter { it.adult }.map { it.id }.toSet()
        var seriesIndex = 0
        streamArray("get_series", { sink.series(it) }) { o ->
            val id = o.str("series_id") ?: return@streamArray null
            SeriesEntity(
                playlistId = pid,
                id = id,
                categoryId = o.str("category_id") ?: "0",
                name = o.str("name") ?: "Series $id",
                poster = o.str("cover"),
                rating = o.str("rating")?.takeIf { it != "0" },
                year = o.str("year") ?: o.str("releaseDate")?.take(4),
                plot = o.str("plot"),
                added = o.long("last_modified") ?: 0,
                backdrop = o.firstString("backdrop_path"),
                genre = o.str("genre"),
                sort = seriesIndex++,
                adult = o.str("category_id") in adultSeries,
                syncGen = gen,
            )
        }

        CatalogResult(epgUrl = defaultEpgUrl)
    }

    private suspend fun categories(action: String, type: ContentType, gen: Int): List<CategoryEntity> =
        getJson("action" to action).arr().orEmpty().mapIndexedNotNull { i, e ->
            val o = e.obj() ?: return@mapIndexedNotNull null
            val id = o.str("category_id") ?: return@mapIndexedNotNull null
            val name = o.str("category_name") ?: id
            CategoryEntity(playlist.id, type, id, name, i, isAdultName(name), gen)
        }

    /**
     * Streams a large JSON array element by element and hands it over in batches, so 50k-item
     * catalogs never sit in memory all at once (TV boxes often have 1.5–2 GB of RAM).
     */
    private suspend fun <T : Any> streamArray(action: String, onBatch: suspend (List<T>) -> Unit, map: (JsonObject) -> T?) {
        val req = Request.Builder().url(api("player_api.php", "action" to action)).header("User-Agent", ua).build()
        http.await(req).use { resp ->
            if (!resp.isSuccessful) throw HttpException(resp.code, "HTTP ${resp.code} for ${req.url.redactedForLog()}")
            val stream = resp.body.byteStream().buffered()
            stream.mark(64)
            var first = -1
            for (i in 0 until 64) {
                val b = stream.read()
                if (b < 0 || !b.toChar().isWhitespace()) { first = b; break }
            }
            stream.reset()
            if (first != '['.code) return // Some panels return {} or "" when a section is empty.
            val batch = ArrayList<T>(BATCH)
            LenientJson.decodeToSequence<JsonElement>(stream, DecodeSequenceMode.ARRAY_WRAPPED).forEach { e ->
                e.obj()?.let(map)?.let(batch::add)
                if (batch.size >= BATCH) {
                    onBatch(ArrayList(batch))
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) onBatch(batch)
        }
    }

    override suspend fun shortEpg(channel: ChannelEntity, gen: Int): List<ProgrammeEntity> {
        val list = getJson("action" to "get_short_epg", "stream_id" to channel.streamRef, "limit" to "6")
            .obj()?.get("epg_listings").arr().orEmpty()
        return list.mapNotNull { e ->
            val o = e.obj() ?: return@mapNotNull null
            val start = o.long("start_timestamp") ?: return@mapNotNull null
            val end = o.long("stop_timestamp") ?: return@mapNotNull null
            ProgrammeEntity(
                playlistId = playlist.id,
                channelKey = channel.key,
                start = start + playlist.epgShiftMinutes * 60L,
                end = end + playlist.epgShiftMinutes * 60L,
                title = decodeB64(o.str("title")),
                description = decodeB64(o.str("description")).take(600).ifBlank { null },
                gen = gen,
            )
        }
    }

    override suspend fun vodDetails(vod: VodEntity): VodDetails? {
        val info = getJson("action" to "get_vod_info", "vod_id" to vod.streamRef).obj()?.get("info").obj() ?: return null
        return VodDetails(
            plot = info.str("plot") ?: info.str("description"),
            backdrop = info.firstString("backdrop_path"),
            poster = info.str("movie_image") ?: info.str("cover_big"),
            genre = info.str("genre"),
            cast = info.str("cast") ?: info.str("actors"),
            director = info.str("director"),
            year = info.str("releasedate")?.take(4) ?: info.str("year"),
            rating = info.str("rating"),
            durationSec = info.int("duration_secs"),
        )
    }

    override suspend fun seriesDetails(series: SeriesEntity, gen: Int): SeriesDetails {
        val root = getJson("action" to "get_series_info", "series_id" to series.id).obj()
        val info = root?.get("info").obj()
        val details = VodDetails(
            plot = info?.str("plot") ?: series.plot,
            backdrop = info?.firstString("backdrop_path"),
            poster = info?.str("cover") ?: series.poster,
            genre = info?.str("genre"),
            cast = info?.str("cast"),
            director = info?.str("director"),
            year = info?.str("releaseDate")?.take(4) ?: series.year,
            rating = info?.str("rating") ?: series.rating,
        )
        // "episodes" is usually {"1":[...],"2":[...]} but some panels send a flat array (or array of arrays).
        val episodesEl = root?.get("episodes")
        val raw: List<JsonObject> = when {
            episodesEl.obj() != null -> episodesEl.obj()!!.values.flatMap { it.arr().orEmpty().mapNotNull { e -> e.obj() } }
            episodesEl.arr() != null -> episodesEl.arr()!!.flatMap { e -> e.arr()?.mapNotNull { it.obj() } ?: listOfNotNull(e.obj()) }
            else -> emptyList()
        }
        val episodes = raw.mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            val epInfo = o["info"].obj()
            EpisodeEntity(
                playlistId = playlist.id,
                seriesId = series.id,
                id = id,
                season = o.int("season") ?: 1,
                episode = o.int("episode_num") ?: 0,
                title = o.str("title") ?: "Episode ${o.str("episode_num").orEmpty()}",
                streamRef = id,
                container = o.str("container_extension") ?: "mp4",
                poster = epInfo?.str("movie_image"),
                plot = epInfo?.str("plot"),
                durationSec = epInfo?.int("duration_secs") ?: 0,
                syncGen = gen,
            )
        }.sortedWith(compareBy({ it.season }, { it.episode }))
        return SeriesDetails(details, episodes)
    }

    override suspend fun resolveLive(channel: ChannelEntity): PlayableStream {
        val ext = if (playlist.liveFormat == "m3u8") "m3u8" else "ts"
        return PlayableStream(
            "${creds.base}/live/${creds.username}/${creds.password}/${channel.streamRef}.$ext",
            requestHeaders, if (ext == "m3u8") "hls" else "ts", true,
        )
    }

    override suspend fun resolveCatchup(channel: ChannelEntity, programme: ProgrammeEntity, offsetSec: Long): PlayableStream? {
        if (channel.archiveDays <= 0) return null
        if (!zoneKnown) runCatching { login() }
        val start = programme.start + offsetSec - playlist.epgShiftMinutes * 60L
        val minutes = ((programme.end - programme.start - offsetSec) / 60 + 2).coerceAtLeast(1)
        val t = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm").format(Instant.ofEpochSecond(start).atZone(serverZone))
        val url = "${creds.base}/timeshift/${creds.username}/${creds.password}/$minutes/$t/${channel.streamRef}.ts"
        return PlayableStream(url, requestHeaders, "ts", false)
    }

    override suspend fun resolveVod(vod: VodEntity) = PlayableStream(
        "${creds.base}/movie/${creds.username}/${creds.password}/${vod.streamRef}.${vod.container ?: "mp4"}",
        requestHeaders, null, false,
    )

    override suspend fun resolveEpisode(series: SeriesEntity, episode: EpisodeEntity) = PlayableStream(
        "${creds.base}/series/${creds.username}/${creds.password}/${episode.streamRef}.${episode.container ?: "mp4"}",
        requestHeaders, null, false,
    )

    private fun decodeB64(s: String?): String =
        s?.let { runCatching { String(java.util.Base64.getMimeDecoder().decode(it)) }.getOrDefault(it) }.orEmpty()

    companion object {
        const val BATCH = 2000
        private val YEAR = Regex("""\((\d{4})\)""")
    }
}
