package io.github.nishankk18.tuneline.provider.epg

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Streaming XMLTV reader. Never holds the document in memory, so 100MB+ guides are fine.
 * The pull parser is injected because android.util.Xml does not exist in JVM unit tests.
 */
class XmltvParser(private val newParser: () -> XmlPullParser) {

    data class Programme(
        val channelId: String,
        val start: Long,
        val stop: Long,
        val title: String,
        val description: String?,
    )

    interface Handler {
        suspend fun channel(id: String, displayNames: List<String>) {}
        /** Return false to stop parsing early. */
        suspend fun programme(p: Programme): Boolean
    }

    suspend fun parse(input: InputStream, handler: Handler) {
        val parser = newParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> readChannel(parser, handler)
                    "programme" -> {
                        val p = readProgramme(parser)
                        if (p != null && !handler.programme(p)) return
                    }
                }
            }
            event = parser.next()
        }
    }

    private suspend fun readChannel(parser: XmlPullParser, handler: Handler) {
        val id = parser.getAttributeValue(null, "id") ?: return skip(parser)
        val names = ArrayList<String>(2)
        val depth = parser.depth
        while (true) {
            val e = parser.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && parser.depth == depth) break
            if (e == XmlPullParser.START_TAG && parser.name == "display-name") {
                readText(parser)?.let(names::add)
            }
        }
        handler.channel(id, names)
    }

    private fun readProgramme(parser: XmlPullParser): Programme? {
        val channel = parser.getAttributeValue(null, "channel")
        val start = parser.getAttributeValue(null, "start")?.let(::parseXmltvTime)
        val stop = parser.getAttributeValue(null, "stop")?.let(::parseXmltvTime)
        var title: String? = null
        var desc: String? = null
        val depth = parser.depth
        while (true) {
            val e = parser.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && parser.depth == depth) break
            if (e == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "title" -> if (title == null) title = readText(parser)
                    "desc" -> if (desc == null) desc = readText(parser)?.take(MAX_DESC)
                }
            }
        }
        if (channel == null || start == null) return null
        // Some feeds omit stop; the importer fixes it up from the next programme.
        return Programme(channel, start, stop ?: 0L, title ?: "", desc)
    }

    /** Reads the text of the current element and leaves the parser on its END_TAG. */
    private fun readText(parser: XmlPullParser): String? {
        val sb = StringBuilder()
        val depth = parser.depth
        while (true) {
            val e = parser.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.TEXT) sb.append(parser.text)
            if (e == XmlPullParser.END_TAG && parser.depth == depth) break
        }
        return sb.toString().trim().ifEmpty { null }
    }

    private fun skip(parser: XmlPullParser) {
        val depth = parser.depth
        while (true) {
            val e = parser.next()
            if (e == XmlPullParser.END_DOCUMENT) return
            if (e == XmlPullParser.END_TAG && parser.depth == depth) return
        }
    }

    companion object {
        const val MAX_DESC = 400

        /** Parses "yyyyMMddHHmmss +zzzz" (seconds and offset optional) into UTC epoch seconds. */
        fun parseXmltvTime(raw: String): Long? {
            val s = raw.trim()
            if (s.length < 12) return null
            return try {
                val y = s.substring(0, 4).toInt()
                val mo = s.substring(4, 6).toInt()
                val d = s.substring(6, 8).toInt()
                val h = s.substring(8, 10).toInt()
                val mi = s.substring(10, 12).toInt()
                var idx = 12
                var sec = 0
                if (s.length >= 14 && s[12].isDigit() && s[13].isDigit()) {
                    sec = s.substring(12, 14).toInt()
                    idx = 14
                }
                var offsetSec = 0
                val rest = s.substring(idx).trim()
                if (rest.length >= 5 && (rest[0] == '+' || rest[0] == '-')) {
                    val sign = if (rest[0] == '-') -1 else 1
                    val oh = rest.substring(1, 3).toInt()
                    val om = rest.substring(3, 5).toInt()
                    offsetSec = sign * (oh * 3600 + om * 60)
                }
                LocalDateTime.of(y, mo, d, h, mi, sec).toEpochSecond(ZoneOffset.UTC) - offsetSec
            } catch (_: Exception) {
                null
            }
        }
    }
}
