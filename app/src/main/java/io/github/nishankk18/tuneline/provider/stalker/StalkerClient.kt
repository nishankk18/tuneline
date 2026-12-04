package io.github.nishankk18.tuneline.provider.stalker

import android.util.Log
import io.github.nishankk18.tuneline.BuildConfig
import io.github.nishankk18.tuneline.core.net.HttpException
import io.github.nishankk18.tuneline.core.net.await
import io.github.nishankk18.tuneline.core.util.LenientJson
import io.github.nishankk18.tuneline.core.util.arr
import io.github.nishankk18.tuneline.core.util.bool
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
import io.github.nishankk18.tuneline.provider.EpgSink
import io.github.nishankk18.tuneline.provider.Page
import io.github.nishankk18.tuneline.provider.PlayableStream
import io.github.nishankk18.tuneline.provider.ProviderClient
import io.github.nishankk18.tuneline.provider.SeriesDetails
import io.github.nishankk18.tuneline.provider.VodDetails
import io.github.nishankk18.tuneline.provider.isAdultName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class StalkerAuthException(message: String) : Exception(message)

/**
 * Talks to Stalker / Ministra middleware the way a MAG250 does: handshake for a token,
 * get_profile with the box identity, then type=itv|vod|series|epg|tv_archive calls.
 * Play URLs come from create_link and carry short-lived tokens, so they are never cached.
 */
class StalkerClient(
    override val playlist: PlaylistEntity,
    private val http: OkHttpClient,
) : ProviderClient {

    private val identity = StalkerIdentity.derive(
        playlist.mac, playlist.serial, playlist.deviceId, playlist.deviceId2, playlist.signature,
    )
    private val zone = ZoneId.systemDefault()
    private val userAgent = playlist.userAgent.ifBlank { MAG_UA }

    private val sessionLock = Mutex()
    @Volatile private var api: String? = null
    @Volatile private var token: String? = null
    @Volatile private var watchdogSec = 120

    /** Episode numbers of series that old portals list inside VOD, remembered from the last page load. */
    private val seriesInVod = java.util.concurrent.ConcurrentHashMap<String, List<Int>>()

    override val vodIsPaged: Boolean get() = true
    override val keepAliveIntervalSec: Int get() = watchdogSec.coerceIn(30, 300)

    override val requestHeaders: Map<String, String>
        get() = buildMap {
            put("User-Agent", userAgent)
            put("X-User-Agent", "Model: ${StalkerIdentity.MODEL}; Link: WiFi")
            put("Cookie", cookie())
            api?.let { put("Referer", PortalDiscovery.refererFor(it)) }
            token?.let { put("Authorization", "Bearer $it") }
        }

    private fun cookie(): String {
        val mac = URLEncoder.encode(identity.mac, "UTF-8")
        val tz = URLEncoder.encode(zone.id, "UTF-8")
        return "mac=$mac; stb_lang=en; timezone=$tz"
    }

    // ---------------------------------------------------------------- session

    private suspend fun ensureSession() {
        if (token != null && api != null) return
        sessionLock.withLock {
            if (token != null && api != null) return
            authenticate()
        }
    }

    private suspend fun reauthenticate(staleToken: String?) {
        sessionLock.withLock {
            if (token != staleToken) return // Someone else already re-authenticated.
            token = null
            authenticate()
        }
    }

    private suspend fun authenticate() {
        val endpoints = api?.let { listOf(it) } ?: PortalDiscovery.candidates(playlist.url)
        var lastError: Exception? = null
        for (endpoint in endpoints) {
            try {
                val t = handshake(endpoint)
                api = endpoint
                token = t
                getProfile()
                if (playlist.username.isNotBlank()) doAuth()
                return
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                debug("auth via $endpoint failed: ${e.message}")
            }
        }
        api = null
        token = null
        throw StalkerAuthException(
            "Could not log in to the portal. Check the portal URL and MAC address." +
                (lastError?.message?.let { "\n($it)" } ?: "")
        )
    }

    private suspend fun handshake(endpoint: String): String {
        api = endpoint
        token = null
        val js = rawCall(endpoint, mapOf("type" to "stb", "action" to "handshake", "token" to "", "prehash" to "0"))
        js.obj()?.str("token")?.let { return it }
        // Some portals want the client to propose a token.
        val proposed = UUID.randomUUID().toString().replace("-", "").uppercase()
        val js2 = rawCall(endpoint, mapOf("type" to "stb", "action" to "handshake", "token" to proposed, "prehash" to "0"))
        return js2.obj()?.str("token") ?: if (js2.obj() != null) proposed else throw StalkerAuthException("No token from handshake")
    }

    private suspend fun getProfile() {
        val ts = System.currentTimeMillis() / 1000
        val metrics = """{"mac":"${identity.mac}","sn":"${identity.serial}","type":"STB","model":"${StalkerIdentity.MODEL}","uid":"${identity.deviceId}","random":""}"""
        val js = rawCall(
            api!!,
            mapOf(
                "type" to "stb", "action" to "get_profile", "hd" to "1",
                "ver" to "ImageDescription: 0.2.18-r23-250; ImageDate: Thu Sep 13 11:31:16 EEST 2018; PORTAL version: 5.6.2; API Version: JS API version: 343; STB API version: 146; Player Engine version: 0x58c",
                "num_banks" to "2", "sn" to identity.serial, "stb_type" to StalkerIdentity.MODEL, "client_type" to "STB",
                "image_version" to "218", "video_out" to "hdmi", "device_id" to identity.deviceId,
                "device_id2" to identity.deviceId2, "signature" to identity.signature, "auth_second_step" to "1",
                "hw_version" to "1.7-BD-00", "not_valid_token" to "0", "metrics" to metrics,
                "hw_version_2" to identity.hwVersion2, "timestamp" to ts.toString(), "api_signature" to "262",
                "prehash" to "0",
            ),
        )
        val profile = js.obj() ?: throw StalkerAuthException("Portal rejected this MAC address")
        profile.int("watchdog_timeout")?.let { watchdogSec = it }
        val blocked = profile.bool("blocked") || profile.str("status") == "1" && profile.str("id") == null
        if (blocked) throw StalkerAuthException(profile.str("msg") ?: profile.str("block_msg") ?: "This MAC address is blocked or not activated")
    }

    private suspend fun doAuth() {
        rawCall(
            api!!,
            mapOf(
                "type" to "stb", "action" to "do_auth", "login" to playlist.username, "password" to playlist.password,
                "device_id" to identity.deviceId, "device_id2" to identity.deviceId2,
            ),
        )
    }

    /** One portal request; returns the "js" element. */
    private suspend fun rawCall(endpoint: String, params: Map<String, String>): JsonElement = withContext(Dispatchers.IO) {
        val url = endpoint.toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
            addQueryParameter("JsHttpRequest", "1-xml")
        }.build()
        val req = Request.Builder().url(url).apply { requestHeaders.forEach { (k, v) -> header(k, v) } }.build()
        http.await(req).use { resp ->
            val body = resp.body.string()
            if (resp.code == 401 || resp.code == 403 || body.contains("Authorization failed", ignoreCase = true)) {
                throw StalkerAuthException("Authorization failed")
            }
            if (!resp.isSuccessful) throw HttpException(resp.code, "Portal HTTP ${resp.code}")
            debug("${params["type"]}/${params["action"]} -> ${body.take(300)}")
            val root = runCatching { LenientJson.parseToJsonElement(body) }.getOrNull()
                ?: throw HttpException(resp.code, "Portal returned non-JSON (wrong URL?)")
            root.obj()?.get("js") ?: JsonNull
        }
    }

    /** Authenticated call with one transparent re-login when the token has expired. */
    private suspend fun call(vararg params: Pair<String, String>): JsonElement {
        ensureSession()
        val used = token
        return try {
            rawCall(api!!, params.toMap())
        } catch (e: StalkerAuthException) {
            reauthenticate(used)
            rawCall(api!!, params.toMap())
        }
    }

    // ---------------------------------------------------------------- account

    override suspend fun login(): AccountInfo {
        ensureSession()
        val info = runCatching { call("type" to "account_info", "action" to "get_main_info").obj() }.getOrNull()
        val expires = info?.let {
            it.str("end_date") ?: it.str("expire_billing_date") ?: it.str("phone")
        }
        return AccountInfo(status = "Active", expires = expires, message = info?.str("fname"))
    }

    override suspend fun keepAlive() {
        runCatching {
            call("type" to "watchdog", "action" to "get_events", "cur_play_type" to "1", "event_active_id" to "0", "init" to "0")
        }
    }

    // ---------------------------------------------------------------- catalog

    override suspend fun syncCatalog(sink: CatalogSink, gen: Int): CatalogResult = coroutineScope {
        val pid = playlist.id
        val genres = call("type" to "itv", "action" to "get_genres").arr().orEmpty().mapNotNull { it.obj() }
            .filter { it.str("id") != "*" }
        val cats = genres.mapIndexedNotNull { i, g ->
            val id = g.str("id") ?: return@mapIndexedNotNull null
            val title = g.str("title") ?: id
            CategoryEntity(pid, ContentType.LIVE, id, title, i, g.bool("censored") || isAdultName(title), gen)
        }
        sink.categories(ContentType.LIVE, cats)
        val adultCats = cats.filter { it.adult }.map { it.id }.toSet()

        var raw = call("type" to "itv", "action" to "get_all_channels").obj()?.get("data").arr().orEmpty().mapNotNull { it.obj() }
        if (raw.isEmpty()) raw = pagedChannels()
        val channels = raw.mapIndexedNotNull { i, o -> toChannel(o, i, adultCats, gen) }
        channels.chunked(2000).forEach { sink.channels(it) }

        // VOD / series lists are paged from the network on demand; only categories are synced.
        val vodCats = runCatching { vodCategories("vod", ContentType.VOD, gen) }.getOrDefault(emptyList())
        sink.categories(ContentType.VOD, vodCats)
        val seriesCats = runCatching { vodCategories("series", ContentType.SERIES, gen) }.getOrDefault(emptyList())
        sink.categories(ContentType.SERIES, seriesCats)
        CatalogResult()
    }

    private suspend fun pagedChannels(): List<JsonObject> = coroutineScope {
        fun params(p: Int) = arrayOf(
            "type" to "itv", "action" to "get_ordered_list", "genre" to "*", "fav" to "0",
            "sortby" to "number", "p" to p.toString(),
        )
        val first = call(*params(1)).obj() ?: return@coroutineScope emptyList()
        val total = first.int("total_items") ?: 0
        val perPage = (first.int("max_page_items") ?: 14).coerceAtLeast(1)
        val pages = ((total + perPage - 1) / perPage).coerceAtMost(500)
        val sem = Semaphore(4)
        val rest = (2..pages).map { p -> async { sem.withPermit { call(*params(p)).obj()?.get("data").arr().orEmpty() } } }.awaitAll()
        (first["data"].arr().orEmpty() + rest.flatten()).mapNotNull { it.obj() }
    }

    private fun toChannel(o: JsonObject, index: Int, adultCats: Set<String>, gen: Int): ChannelEntity? {
        val id = o.str("id") ?: return null
        val cmd = o.str("cmd") ?: return null
        val archive = o.bool("tv_archive") || (o.int("tv_archive_duration") ?: 0) > 0 && o.str("tv_archive") == null
        val duration = o.int("tv_archive_duration") ?: 0
        // Portals report the archive depth in hours on most builds, days on a few.
        val days = if (duration > 14) (duration + 23) / 24 else duration.coerceAtLeast(1)
        val genre = o.str("tv_genre_id") ?: "0"
        return ChannelEntity(
            playlistId = playlist.id,
            key = id,
            categoryId = genre,
            number = o.int("number") ?: (index + 1),
            name = o.str("name") ?: "Channel $id",
            logo = absolutize(o.str("logo"), logo = true),
            epgId = o.str("xmltv_id"),
            streamRef = cmd,
            extId = id,
            catchupType = if (archive) "provider" else null,
            archiveDays = if (archive) days else 0,
            sort = index,
            adult = genre in adultCats || o.bool("censored"),
            syncGen = gen,
        )
    }

    private suspend fun vodCategories(type: String, ct: ContentType, gen: Int): List<CategoryEntity> =
        call("type" to type, "action" to "get_categories").arr().orEmpty().mapNotNull { it.obj() }
            .filter { it.str("id") != "*" }
            .mapIndexedNotNull { i, o ->
                val id = o.str("id") ?: return@mapIndexedNotNull null
                val title = o.str("title") ?: id
                CategoryEntity(playlist.id, ct, id, title, i, o.bool("censored") || isAdultName(title), gen)
            }

    private fun absolutize(path: String?, logo: Boolean = false): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val base = api?.let(PortalDiscovery::assetBase) ?: return null
        val origin = base.toHttpUrl().let { "${it.scheme}://${it.host}:${it.port}" }
        return when {
            path.startsWith("/") -> origin + path
            logo -> "${base}misc/logos/320/$path"
            else -> base + path
        }
    }

    // ---------------------------------------------------------------- VOD

    override suspend fun vodPage(categoryId: String?, page: Int, search: String?): Page<VodEntity> {
        val js = call(*listPageParams("vod", categoryId, page, search)).obj() ?: return Page(emptyList(), false)
        val items = js["data"].arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            if (o.bool("is_series")) {
                seriesInVod[id] = o["series"].arr().orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
            }
            VodEntity(
                playlistId = playlist.id,
                id = id,
                categoryId = o.str("category_id") ?: categoryId.orEmpty(),
                name = o.str("name") ?: o.str("o_name") ?: "Movie $id",
                poster = absolutize(o.str("screenshot_uri") ?: o.str("pic")),
                rating = o.str("rating_imdb")?.takeIf { it != "0" && it != "N/A" } ?: o.str("rating_kinopoisk"),
                year = o.str("year")?.take(4),
                plot = o.str("description"),
                genre = o.str("genres_str"),
                streamRef = o.str("cmd").orEmpty(),
                // Old portals list series inside VOD; flagged so the UI opens episodes instead.
                container = if (o.bool("is_series")) SERIES_IN_VOD else null,
                adult = o.bool("censored"),
            )
        }
        return Page(items, hasMore(js, page))
    }

    override suspend fun seriesPage(categoryId: String?, page: Int, search: String?): Page<SeriesEntity> {
        val js = call(*listPageParams("series", categoryId, page, search)).obj() ?: return Page(emptyList(), false)
        val items = js["data"].arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            SeriesEntity(
                playlistId = playlist.id,
                id = id,
                categoryId = o.str("category_id") ?: categoryId.orEmpty(),
                name = o.str("name") ?: "Series $id",
                poster = absolutize(o.str("screenshot_uri") ?: o.str("pic")),
                rating = o.str("rating_imdb")?.takeIf { it != "0" && it != "N/A" },
                year = o.str("year")?.take(4),
                plot = o.str("description"),
                genre = o.str("genres_str"),
                streamRef = o.str("cmd"),
                adult = o.bool("censored"),
            )
        }
        return Page(items, hasMore(js, page))
    }

    private fun listPageParams(type: String, categoryId: String?, page: Int, search: String?): Array<Pair<String, String>> =
        buildList {
            add("type" to type)
            add("action" to "get_ordered_list")
            add("category" to (categoryId ?: "*"))
            add("genre" to "*")
            add("sortby" to "added")
            add("fav" to "0")
            add("p" to page.toString())
            if (!search.isNullOrBlank()) add("search" to search)
        }.toTypedArray()

    private fun hasMore(js: JsonObject, page: Int): Boolean {
        val total = js.int("total_items") ?: return false
        val per = (js.int("max_page_items") ?: 14).coerceAtLeast(1)
        return page * per < total
    }

    override suspend fun vodDetails(vod: VodEntity): VodDetails? = VodDetails(plot = vod.plot, poster = vod.poster)

    override suspend fun seriesDetails(series: SeriesEntity, gen: Int): SeriesDetails {
        // Series listed inside VOD (old portals): episodes are numbers on the movie itself.
        if (series.categoryId == SERIES_IN_VOD) {
            val numbers = seriesInVod[series.id] ?: call(
                "type" to "vod", "action" to "get_ordered_list", "movie_id" to series.id, "p" to "1",
            ).obj()?.get("data").arr()?.firstOrNull()?.obj()?.get("series").arr().orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
            val eps = numbers.map { n -> episode(series, "e$n", 1, n, "Episode $n", series.streamRef.orEmpty(), true, gen) }
            return SeriesDetails(VodDetails(plot = series.plot, poster = series.poster), eps)
        }

        val seasons = call(
            "type" to "series", "action" to "get_ordered_list", "movie_id" to series.id,
            "season_id" to "0", "episode_id" to "0", "p" to "1",
        ).obj()?.get("data").arr().orEmpty().mapNotNull { it.obj() }

        val episodes = ArrayList<EpisodeEntity>()
        seasons.forEachIndexed { si, s ->
            val seasonNo = s.int("season_number") ?: NUM.find(s.str("name").orEmpty())?.value?.toIntOrNull() ?: (si + 1)
            val numbers = s["series"].arr().orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
            val seasonCmd = s.str("cmd")
            if (numbers.isNotEmpty() && seasonCmd != null) {
                numbers.forEach { n ->
                    episodes += episode(series, "${s.str("id")}:$n", seasonNo, n, "Episode $n", seasonCmd, true, gen)
                }
            } else {
                val seasonId = s.str("id") ?: return@forEachIndexed
                call(
                    "type" to "series", "action" to "get_ordered_list", "movie_id" to series.id,
                    "season_id" to seasonId, "episode_id" to "0", "p" to "1",
                ).obj()?.get("data").arr().orEmpty().mapNotNull { it.obj() }.forEachIndexed { ei, e ->
                    val n = e.int("series_number") ?: NUM.find(e.str("name").orEmpty())?.value?.toIntOrNull() ?: (ei + 1)
                    episodes += episode(
                        series, e.str("id") ?: "$seasonId:$n", seasonNo, n,
                        e.str("name") ?: "Episode $n", e.str("cmd").orEmpty(), false, gen,
                    )
                }
            }
        }
        return SeriesDetails(VodDetails(plot = series.plot, poster = series.poster), episodes)
    }

    private fun episode(
        series: SeriesEntity, id: String, season: Int, n: Int, title: String, cmd: String, useSeriesParam: Boolean, gen: Int,
    ) = EpisodeEntity(
        playlistId = playlist.id, seriesId = series.id, id = id, season = season, episode = n, title = title,
        streamRef = cmd, container = if (useSeriesParam) "series-param" else null, poster = series.poster, syncGen = gen,
    )

    // ---------------------------------------------------------------- EPG

    override suspend fun syncEpg(channels: List<ChannelEntity>, sink: EpgSink, gen: Int, pastDays: Int, futureDays: Int): Boolean {
        val period = (futureDays * 24).coerceIn(6, 72)
        val js = call("type" to "itv", "action" to "get_epg_info", "period" to period.toString()).obj() ?: return false
        val data = js["data"]
        val byChannel: Map<String, List<JsonObject>> = when {
            data.obj() != null -> data.obj()!!.mapValues { (_, v) -> v.arr().orEmpty().mapNotNull { it.obj() } }
            data.arr() != null -> data.arr()!!.mapNotNull { it.obj() }.groupBy { it.str("ch_id").orEmpty() }
            else -> return false
        }
        val known = channels.associateBy { it.extId ?: it.key }
        val batch = ArrayList<ProgrammeEntity>(2000)
        for ((chId, list) in byChannel) {
            val ch = known[chId] ?: continue
            for (o in list) {
                toProgramme(o, ch.key, gen)?.let(batch::add)
                if (batch.size >= 2000) { sink.programmes(batch.toList()); batch.clear() }
            }
        }
        if (batch.isNotEmpty()) sink.programmes(batch)
        return byChannel.isNotEmpty()
    }

    override suspend fun shortEpg(channel: ChannelEntity, gen: Int): List<ProgrammeEntity> =
        call("type" to "itv", "action" to "get_short_epg", "ch_id" to (channel.extId ?: channel.key), "size" to "10")
            .arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { toProgramme(it, channel.key, gen) }

    override suspend fun archiveEpg(channel: ChannelEntity, day: LocalDate, gen: Int): List<ProgrammeEntity> {
        val out = ArrayList<ProgrammeEntity>()
        var page = 1
        while (page <= 10) {
            val js = call(
                "type" to "epg", "action" to "get_simple_data_table", "ch_id" to (channel.extId ?: channel.key),
                "date" to day.toString(), "p" to page.toString(),
            ).obj() ?: break
            js["data"].arr().orEmpty().mapNotNull { it.obj() }.mapNotNullTo(out) { toProgramme(it, channel.key, gen) }
            if (!hasMore(js, page)) break
            page++
        }
        return out
    }

    private fun toProgramme(o: JsonObject, channelKey: String, gen: Int): ProgrammeEntity? {
        val start = o.long("start_timestamp") ?: return null
        val end = o.long("stop_timestamp") ?: return null
        val shift = playlist.epgShiftMinutes * 60L
        return ProgrammeEntity(
            playlistId = playlist.id,
            channelKey = channelKey,
            start = start + shift,
            end = end + shift,
            title = o.str("name") ?: "",
            description = o.str("descr")?.take(600),
            extId = o.str("id"),
            archived = o.bool("mark_archive"),
            gen = gen,
        )
    }

    // ---------------------------------------------------------------- playback

    private suspend fun createLink(type: String, cmd: String, series: String = ""): String {
        val js = call(
            "type" to type, "action" to "create_link", "cmd" to cmd, "series" to series,
            "forced_storage" to "undefined", "disable_ad" to "0", "download" to "0",
        )
        val linkCmd = js.obj()?.str("cmd") ?: (js as? JsonPrimitive)?.content
        return extractStreamUrl(linkCmd) ?: extractStreamUrl(cmd)?.takeIf { it.startsWith("http") && !it.contains("localhost") }
            ?: error(js.obj()?.str("error")?.let { "Portal error: $it" } ?: "Portal did not return a stream link")
    }

    private fun playable(url: String, live: Boolean) = PlayableStream(
        url = url,
        headers = mapOf("User-Agent" to userAgent),
        format = null,
        isLive = live,
    )

    override suspend fun resolveLive(channel: ChannelEntity) = playable(createLink("itv", channel.streamRef), true)

    override suspend fun resolveCatchup(channel: ChannelEntity, programme: ProgrammeEntity, offsetSec: Long): PlayableStream? {
        if (channel.archiveDays <= 0) return null
        val progId = programme.extId ?: return null
        val url = createLink("tv_archive", "auto /media/$progId.mpg")
        return playable(url, false)
    }

    override suspend fun resolveVod(vod: VodEntity) = playable(createLink("vod", vod.streamRef), false)

    override suspend fun resolveEpisode(series: SeriesEntity, episode: EpisodeEntity): PlayableStream {
        val seriesParam = if (episode.container == "series-param") episode.episode.toString() else ""
        return playable(createLink("vod", episode.streamRef, seriesParam), false)
    }

    private fun debug(msg: String) {
        if (BuildConfig.DEBUG) Log.d("Stalker", msg.replace(identity.mac, "<mac>"))
    }

    companion object {
        const val MAG_UA =
            "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"

        /** Marker category id for series that a portal lists inside VOD. */
        const val SERIES_IN_VOD = "__series_in_vod__"
        private val NUM = Regex("""\d+""")
    }
}
