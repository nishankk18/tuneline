package io.github.nishankk18.tuneline.provider.epg

import io.github.nishankk18.tuneline.core.net.await
import io.github.nishankk18.tuneline.core.net.HttpException
import io.github.nishankk18.tuneline.core.net.redactedForLog
import io.github.nishankk18.tuneline.core.util.maybeGunzip
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.provider.EpgSink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import kotlin.coroutines.coroutineContext

/** Matches XMLTV channel ids / display names to playlist channel keys. */
class EpgChannelMatcher(channels: List<ChannelEntity>) {
    private val byId = HashMap<String, MutableList<String>>()
    private val byName = HashMap<String, MutableList<String>>()
    private val aliases = HashMap<String, List<String>>()

    init {
        for (c in channels) {
            c.epgId?.takeIf { it.isNotBlank() }?.let { byId.getOrPut(it.lowercase()) { mutableListOf() }.add(c.key) }
            byName.getOrPut(normalizeName(c.name)) { mutableListOf() }.add(c.key)
        }
    }

    /** Called for each XMLTV <channel>; records a name-based alias when the id is unknown to the playlist. */
    fun registerXmltvChannel(id: String, displayNames: List<String>) {
        val lower = id.lowercase()
        if (byId.containsKey(lower)) return
        val keys = LinkedHashSet<String>()
        for (n in displayNames) byName[normalizeName(n)]?.let(keys::addAll)
        if (keys.isEmpty()) byName[normalizeName(id)]?.let(keys::addAll)
        if (keys.isNotEmpty()) aliases[lower] = keys.toList()
    }

    fun keysFor(xmltvChannelId: String): List<String>? = xmltvChannelId.lowercase().let { byId[it] ?: aliases[it] }

    val hasAnyId: Boolean get() = byId.isNotEmpty()

    companion object {
        private val PREFIX = Regex("""^[a-z]{2,4}\s*[:|\-]\s*""")
        private val QUALITY = Regex("""\b(fhd|uhd|hd|sd|4k|8k|hevc|h265|hq|lq|backup|\(?\d{3,4}p\)?)\b""")
        private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")

        fun normalizeName(name: String): String {
            var n = name.lowercase().trim()
            n = PREFIX.replace(n, "")
            n = QUALITY.replace(n, " ")
            return NON_ALNUM.replace(n, "")
        }
    }
}

/** Which programmes to keep: a little history for every channel, more for catch-up channels. */
data class EpgWindow(
    val nowSec: Long,
    val futureDays: Int,
    /** Cap on history kept for channels with an archive. */
    val maxPastDays: Int,
    /** History kept for channels without an archive (so the programme that is on now survives). */
    val defaultPastSec: Long = 4 * 3600L,
)

/**
 * Downloads an XMLTV document (plain or gzipped) and streams matching programmes into [EpgSink].
 * Each XMLTV channel's programmes are stored once under the guide key "x:<id>"; [guideMap] collects
 * which playlist channels use which guide (many IPTV channels are HD/FHD/SD copies of one guide).
 */
class XmltvImporter(
    private val http: OkHttpClient,
    private val newParser: () -> XmlPullParser,
) {
    suspend fun import(
        url: String,
        headers: Map<String, String>,
        playlistId: Long,
        channels: List<ChannelEntity>,
        sink: EpgSink,
        gen: Int,
        window: EpgWindow,
        shiftMinutes: Int,
        guideMap: MutableMap<String, String>,
    ): Int = withContext(Dispatchers.IO) {
        if (url.startsWith("file://") || url.startsWith("/")) {
            return@withContext java.io.File(url.removePrefix("file://")).inputStream().use {
                importStream(it, playlistId, channels, sink, gen, window, shiftMinutes, guideMap)
            }
        }
        val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        http.await(req).use { resp ->
            if (!resp.isSuccessful) throw HttpException(resp.code, "EPG HTTP ${resp.code} for ${req.url.redactedForLog()}")
            importStream(resp.body.byteStream(), playlistId, channels, sink, gen, window, shiftMinutes, guideMap)
        }
    }

    suspend fun importStream(
        raw: InputStream,
        playlistId: Long,
        channels: List<ChannelEntity>,
        sink: EpgSink,
        gen: Int,
        window: EpgWindow,
        shiftMinutes: Int,
        guideMap: MutableMap<String, String>,
    ): Int {
        val ctx = coroutineContext
        val matcher = EpgChannelMatcher(channels)
        val archiveDays = channels.associate { it.key to it.archiveDays }
        val toSec = window.nowSec + window.futureDays.coerceAtLeast(1) * 86_400L
        val cutoffs = HashMap<String, Long>()
        val shift = shiftMinutes * 60L
        val batch = ArrayList<ProgrammeEntity>(BATCH)
        var count = 0
        // Buffer the previous programme per channel so a missing stop time can borrow the next start.
        val pendingNoStop = HashMap<String, XmltvParser.Programme>()

        fun cutoffFor(guideKey: String, keys: List<String>): Long = cutoffs.getOrPut(guideKey) {
            val days = keys.maxOf { archiveDays[it] ?: 0 }.coerceAtMost(window.maxPastDays)
            if (days > 0) window.nowSec - days * 86_400L else window.nowSec - window.defaultPastSec
        }

        fun emit(p: XmltvParser.Programme, keys: List<String>) {
            val start = p.start + shift
            val end = p.stop + shift
            val guideKey = "x:" + p.channelId.lowercase()
            if (end <= start || start > toSec || end < cutoffFor(guideKey, keys)) return
            batch += ProgrammeEntity(
                playlistId = playlistId, channelKey = guideKey, start = start, end = end,
                title = p.title, description = p.description, gen = gen,
            )
            count++
            if (keys.firstOrNull()?.let { guideMap[it] } != guideKey) for (k in keys) guideMap.putIfAbsent(k, guideKey)
        }

        val parser = XmltvParser(newParser)
        maybeGunzip(raw).use { input ->
            parser.parse(input, object : XmltvParser.Handler {
                override suspend fun channel(id: String, displayNames: List<String>) =
                    matcher.registerXmltvChannel(id, displayNames)

                override suspend fun programme(p: XmltvParser.Programme): Boolean {
                    ctx.ensureActive()
                    val keys = matcher.keysFor(p.channelId) ?: return true
                    pendingNoStop.remove(p.channelId)?.let { prev -> emit(prev.copy(stop = p.start), keys) }
                    if (p.stop == 0L) pendingNoStop[p.channelId] = p else emit(p, keys)
                    if (batch.size >= BATCH) {
                        sink.programmes(ArrayList(batch))
                        batch.clear()
                    }
                    return true
                }
            })
        }
        if (batch.isNotEmpty()) sink.programmes(batch)
        return count
    }

    companion object {
        const val BATCH = 2000
    }
}
