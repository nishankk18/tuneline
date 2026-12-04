package io.github.nishankk18.tuneline.provider.m3u

import io.github.nishankk18.tuneline.core.net.DEFAULT_USER_AGENT
import io.github.nishankk18.tuneline.core.net.HttpException
import io.github.nishankk18.tuneline.core.net.await
import io.github.nishankk18.tuneline.core.net.parseHeaderLines
import io.github.nishankk18.tuneline.core.net.redactedForLog
import io.github.nishankk18.tuneline.core.net.toHeaderLines
import io.github.nishankk18.tuneline.core.util.maybeGunzip
import io.github.nishankk18.tuneline.core.util.sha1Hex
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
import io.github.nishankk18.tuneline.provider.catchup.CatchupUrlBuilder
import io.github.nishankk18.tuneline.provider.isAdultName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Decides whether an M3U entry is live TV, a movie or a series episode. */
object M3uClassifier {
    private val VIDEO_EXT = setOf("mp4", "mkv", "avi", "mov", "wmv", "m4v", "webm", "flv", "mpg")
    private val VOD_GROUP = Regex("""(?i)^\s*(vod|movies?|films?|cinema)\b""")
    private val SERIES_GROUP = Regex("""(?i)^\s*(series|tv\s*shows?|shows)\b""")
    val EPISODE = Regex("""^(.*?)[\s._\-|]*[Ss](\d{1,2})\s*[Ee](\d{1,3})\b""")

    fun classify(e: M3uEntry): ContentType {
        val path = e.url.substringBefore('?').lowercase()
        if ("/series/" in path) return ContentType.SERIES
        if ("/movie/" in path || "/movies/" in path) return ContentType.VOD
        when (e.attrs["tvg-type"]?.lowercase() ?: e.attrs["type"]?.lowercase()) {
            "movie", "movies", "vod" -> return ContentType.VOD
            "series", "tvshow" -> return ContentType.SERIES
            "live" -> return ContentType.LIVE
        }
        val ext = path.substringAfterLast('.', "")
        val looksLikeEpisode = EPISODE.containsMatchIn(e.name)
        if (ext in VIDEO_EXT) return if (looksLikeEpisode) ContentType.SERIES else ContentType.VOD
        if (SERIES_GROUP.containsMatchIn(e.group) && looksLikeEpisode) return ContentType.SERIES
        if (VOD_GROUP.containsMatchIn(e.group)) return ContentType.VOD
        return ContentType.LIVE
    }
}

class M3uClient(
    override val playlist: PlaylistEntity,
    private val http: OkHttpClient,
    private val catchup: CatchupUrlBuilder = CatchupUrlBuilder(),
) : ProviderClient {

    private val ua get() = playlist.userAgent.ifBlank { DEFAULT_USER_AGENT }

    override val requestHeaders: Map<String, String> get() = mapOf("User-Agent" to ua)

    /**
     * "Connect & save" check: the link must answer and look like a playlist. Only the first few
     * KB are read; the full download happens in the catalog sync.
     */
    override suspend fun login(): AccountInfo = withContext(Dispatchers.IO) {
        val url = playlist.url.trim()
        if (url.startsWith(FreeTv.SCHEME)) return@withContext AccountInfo(status = "Free channels")
        if (url.startsWith("file://") || url.startsWith("/")) {
            if (!File(url.removePrefix("file://")).canRead()) throw java.io.IOException("Can't read $url")
            return@withContext AccountInfo(status = "M3U playlist")
        }
        val req = Request.Builder().url(url).header("User-Agent", ua).header("Range", "bytes=0-4095").build()
        http.await(req).use { resp ->
            if (!resp.isSuccessful) throw HttpException(resp.code, "Playlist link answered HTTP ${resp.code}")
            val head = resp.body.source().let { src ->
                src.request(4096)
                val bytes = src.buffer.snapshot(minOf(4096L, src.buffer.size).toInt()).toByteArray()
                // Compressed playlists are checked during the sync instead.
                if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) return@withContext AccountInfo(status = "M3U playlist")
                String(bytes, Charsets.UTF_8)
            }
            if (!head.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U") && !head.contains("#EXTINF")) {
                throw java.io.IOException("That link doesn't return an M3U playlist")
            }
        }
        AccountInfo(status = "M3U playlist")
    }

    override suspend fun syncCatalog(sink: CatalogSink, gen: Int): CatalogResult = withContext(Dispatchers.IO) {
        val url = playlist.url.trim()
        val ingest = Ingest(sink, gen)
        when {
            url.startsWith(FreeTv.SCHEME) -> {
                // One list per language; a list that fails doesn't stop the others loading.
                val failed = ArrayList<String>()
                var lastError: Exception? = null
                val langs = FreeTv.languages(url)
                for (lang in langs) {
                    try {
                        val req = Request.Builder().url(FreeTv.sourceUrl(lang)).header("User-Agent", ua).build()
                        http.await(req).use { resp ->
                            if (!resp.isSuccessful) throw HttpException(resp.code, "HTTP ${resp.code}")
                            ingest.read(resp.body.byteStream(), language = lang.name)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed += lang.name
                        lastError = e
                    }
                }
                if (langs.isEmpty()) throw java.io.IOException("Pick at least one Free TV language")
                if (failed.size == langs.size) throw lastError ?: java.io.IOException("Couldn't load Free TV")
                // The lists' own guide address points at an almost empty file, so Free TV has no guide.
                val result = ingest.finish(withGuide = false)
                // Failing here (after the others are saved) skips the cleanup that would otherwise
                // delete the missing language's channels until the next update.
                if (failed.isNotEmpty()) {
                    throw java.io.IOException(
                        "Couldn't load the ${failed.joinToString(", ")} channels (${lastError?.message ?: "error"}); kept them from the last update",
                    )
                }
                result
            }
            url.startsWith("file://") || url.startsWith("/") -> {
                File(url.removePrefix("file://")).inputStream().use { ingest.read(it) }
                ingest.finish()
            }
            else -> {
                val req = Request.Builder().url(url).header("User-Agent", ua).build()
                http.await(req).use { resp ->
                    if (!resp.isSuccessful) throw HttpException(resp.code, "Playlist HTTP ${resp.code} for ${req.url.redactedForLog()}")
                    ingest.read(resp.body.byteStream())
                }
                ingest.finish()
            }
        }
    }

    /** Collects entries from one or more M3U sources into the sink, numbering channels across all of them. */
    private inner class Ingest(private val sink: CatalogSink, private val gen: Int) {
        private val pid = playlist.id
        private val liveCats = LinkedHashMap<String, CategoryEntity>()
        private val vodCats = LinkedHashMap<String, CategoryEntity>()
        private val seriesCats = LinkedHashMap<String, CategoryEntity>()
        private val seenKeys = HashMap<String, Int>()
        private val channels = ArrayList<ChannelEntity>(BATCH)
        private val vods = ArrayList<VodEntity>(BATCH)
        private val series = LinkedHashMap<String, SeriesEntity>()
        private val episodes = ArrayList<EpisodeEntity>(BATCH)
        private val guides = LinkedHashSet<String>()
        private var liveIndex = 0
        private var vodIndex = 0
        private var autoNumber = 0

        private fun categoryId(name: String) = name.ifBlank { "Uncategorized" }

        private fun cat(map: LinkedHashMap<String, CategoryEntity>, type: ContentType, name: String): String {
            val id = categoryId(name)
            map.getOrPut(id) { CategoryEntity(pid, type, id, id, map.size, isAdultName(id), gen) }
            return id
        }

        private var labelled = false

        /** Languages in the order they were read; groups A–Z within each, "Other" last. */
        private fun byLanguageThenName(cats: Collection<CategoryEntity>): List<CategoryEntity> {
            val langOrder = cats.map { it.name.substringBefore(" · ") }.distinct()
            return cats.sortedWith(
                compareBy<CategoryEntity> { langOrder.indexOf(it.name.substringBefore(" · ")) }
                    .thenBy { it.name.endsWith(" · Other") }
                    .thenBy { it.name.lowercase() },
            ).mapIndexed { i, cat -> cat.copy(sort = i) }
        }

        /** Reads one playlist. [language] (Free TV) becomes the start of every group name. */
        suspend fun read(raw: java.io.InputStream, language: String? = null) {
            if (language != null) labelled = true
            var header = M3uHeader()
            maybeGunzip(raw).bufferedReader().use { reader ->
                M3uParser.parse(reader, onHeader = { header = it; guides += it.tvgUrls }) { original ->
                    val e = if (language != null) original.copy(group = FreeTv.group(language, original.group)) else original
                    if (e.drm) return@parse // Widevine/ClearKey streams can't be played without a license server.
                    when (M3uClassifier.classify(e)) {
                        ContentType.LIVE -> {
                            val catId = cat(liveCats, ContentType.LIVE, e.group)
                            val base = sha1Hex("${e.tvgId.orEmpty()}|${e.group}|${e.name}").take(16)
                            val dup = seenKeys.merge(base, 1, Int::plus)!!
                            val key = if (dup == 1) base else "$base-$dup"
                            autoNumber++
                            val headers = e.headers.toMutableMap()
                            if (e.isDash) headers["X-Iptv-Format"] = "dash"
                            val mode = e.catchup ?: header.catchup
                            val days = e.catchupDays ?: if (mode != null) header.catchupDays.takeIf { it > 0 } ?: 7 else 0
                            channels += ChannelEntity(
                                playlistId = pid,
                                key = key,
                                categoryId = catId,
                                number = e.chno ?: autoNumber,
                                name = e.name,
                                logo = e.logo,
                                epgId = e.tvgId ?: e.tvgName,
                                streamRef = e.url,
                                catchupType = mode,
                                catchupSource = e.catchupSource ?: header.catchupSource,
                                archiveDays = if (mode != null || e.catchupSource != null) days else 0,
                                headers = headers.toHeaderLines(),
                                sort = liveIndex++,
                                adult = isAdultName(e.group),
                                syncGen = gen,
                            )
                            if (channels.size >= BATCH) { sink.channels(channels.toList()); channels.clear() }
                        }
                        ContentType.VOD -> {
                            val catId = cat(vodCats, ContentType.VOD, e.group)
                            vods += VodEntity(
                                playlistId = pid,
                                id = sha1Hex(e.url).take(16),
                                categoryId = catId,
                                name = e.name,
                                poster = e.logo,
                                year = YEAR.find(e.name)?.groupValues?.get(1),
                                streamRef = e.url,
                                container = e.url.substringBefore('?').substringAfterLast('.', "").takeIf { it.length in 2..4 },
                                sort = vodIndex,
                                added = (Int.MAX_VALUE - vodIndex).toLong(),
                                adult = isAdultName(e.group),
                                syncGen = gen,
                            )
                            vodIndex++
                            if (vods.size >= BATCH) { sink.vods(vods.toList()); vods.clear() }
                        }
                        ContentType.SERIES -> {
                            val m = M3uClassifier.EPISODE.find(e.name)
                            val show = m?.groupValues?.get(1)?.trim()?.trimEnd('-', '|', ':')?.trim()?.ifBlank { null } ?: e.name
                            val season = m?.groupValues?.get(2)?.toIntOrNull() ?: 1
                            val ep = m?.groupValues?.get(3)?.toIntOrNull() ?: (episodes.size + 1)
                            val catId = cat(seriesCats, ContentType.SERIES, e.group)
                            val seriesId = sha1Hex("$catId|$show").take(16)
                            series.getOrPut(seriesId) {
                                SeriesEntity(
                                    playlistId = pid, id = seriesId, categoryId = catId, name = show, poster = e.logo,
                                    sort = series.size, added = (Int.MAX_VALUE - series.size).toLong(),
                                    adult = isAdultName(e.group), syncGen = gen,
                                )
                            }
                            episodes += EpisodeEntity(
                                playlistId = pid, seriesId = seriesId, id = sha1Hex(e.url).take(16),
                                season = season, episode = ep, title = e.name, streamRef = e.url,
                                container = e.url.substringBefore('?').substringAfterLast('.', "").takeIf { it.length in 2..4 },
                                poster = e.logo, syncGen = gen,
                            )
                            if (episodes.size >= BATCH) { sink.episodes(episodes.toList()); episodes.clear() }
                        }
                    }

                }
            }
        }

        suspend fun finish(withGuide: Boolean = true): CatalogResult {
            if (channels.isNotEmpty()) sink.channels(channels)
            if (vods.isNotEmpty()) sink.vods(vods)
            if (series.isNotEmpty()) series.values.chunked(BATCH).forEach { sink.series(it) }
            if (episodes.isNotEmpty()) sink.episodes(episodes)
            sink.categories(ContentType.LIVE, if (labelled) byLanguageThenName(liveCats.values) else liveCats.values.toList())
            sink.categories(ContentType.VOD, vodCats.values.toList())
            sink.categories(ContentType.SERIES, seriesCats.values.toList())
            return CatalogResult(epgUrl = if (withGuide) guides.joinToString(",").ifBlank { null } else null)
        }
    }

    override suspend fun seriesDetails(series: SeriesEntity, gen: Int): SeriesDetails =
        SeriesDetails(VodDetails(plot = series.plot, poster = series.poster), emptyList())

    override suspend fun resolveLive(channel: ChannelEntity): PlayableStream = stream(channel.streamRef, channel.headers, true)

    override suspend fun resolveCatchup(channel: ChannelEntity, programme: ProgrammeEntity, offsetSec: Long): PlayableStream? {
        if (channel.archiveDays <= 0) return null
        val url = catchup.build(
            streamUrl = channel.streamRef,
            mode = channel.catchupType,
            source = channel.catchupSource,
            start = programme.start + offsetSec,
            end = programme.end,
        ) ?: return null
        return stream(url, channel.headers, false)
    }

    override suspend fun resolveVod(vod: VodEntity) = stream(vod.streamRef, null, false)

    override suspend fun resolveEpisode(series: SeriesEntity, episode: EpisodeEntity) = stream(episode.streamRef, null, false)

    private fun stream(url: String, headerLines: String?, live: Boolean): PlayableStream {
        val headers = parseHeaderLines(headerLines).toMutableMap()
        val format = headers.remove("X-Iptv-Format")
        if (!headers.containsKey("User-Agent")) headers["User-Agent"] = ua
        return PlayableStream(url, headers, format, live)
    }

    companion object {
        const val BATCH = 2000
        private val YEAR = Regex("""\((\d{4})\)""")
    }
}
