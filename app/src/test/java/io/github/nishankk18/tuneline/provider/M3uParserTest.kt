package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.provider.m3u.M3uClassifier
import io.github.nishankk18.tuneline.provider.m3u.M3uEntry
import io.github.nishankk18.tuneline.provider.m3u.M3uHeader
import io.github.nishankk18.tuneline.provider.m3u.M3uParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {
    private fun parse(): Pair<M3uHeader, List<M3uEntry>> {
        var header = M3uHeader()
        val entries = mutableListOf<M3uEntry>()
        val stream = javaClass.getResourceAsStream("/fixtures/quirks.m3u")!!
        runTest { M3uParser.parse(stream.bufferedReader(), onHeader = { header = it }) { entries += it } }
        return header to entries
    }

    @Test fun header_withBomAndMultipleEpgUrls() {
        val (h, _) = parse()
        assertEquals(listOf("http://epg.example.com/a.xml.gz", "http://epg.example.com/b.xml"), h.tvgUrls)
        assertEquals("shift", h.catchup)
        assertEquals(5, h.catchupDays)
    }

    @Test fun displayName_keepsCommasAfterQuotedAttributes() {
        val (_, e) = parse()
        assertEquals("BBC One, HD", e[0].name)
        assertEquals("UK, News", e[0].group)
        assertEquals("bbc1.uk", e[0].tvgId)
        assertEquals("http://logo/bbc1.png", e[0].logo)
    }

    @Test fun vlcOptsAndPipeHeaders() {
        val (_, e) = parse()
        assertEquals("MyAgent/1.0", e[0].headers["User-Agent"])
        assertEquals("http://ref.example.com/", e[0].headers["Referer"])
        assertEquals("http://fs.example.com/sky/index.m3u8?token=abc", e[1].url)
        assertEquals("Kodi/20", e[1].headers["User-Agent"])
        assertEquals("http://kodi", e[1].headers["Referer"])
        // Options don't leak into the next entry.
        assertTrue(e[2].headers.isEmpty())
    }

    @Test fun emptyTvgIdIsNull_andExtgrpIsUsed() {
        val (_, e) = parse()
        assertNull(e[1].tvgId)
        assertEquals("flussonic", e[1].catchup)
        assertEquals(3, e[1].catchupDays)
        assertEquals("Misc", e[2].group)
        assertEquals("No Group Channel", e[2].name)
    }

    @Test fun classification() {
        val (_, e) = parse()
        assertEquals(ContentType.LIVE, M3uClassifier.classify(e[0]))
        assertEquals(ContentType.LIVE, M3uClassifier.classify(e[2]))
        assertEquals(ContentType.VOD, M3uClassifier.classify(e[3]))
        assertEquals(ContentType.SERIES, M3uClassifier.classify(e[4]))
        val m = M3uClassifier.EPISODE.find(e[4].name)!!
        assertEquals("Breaking Bad", m.groupValues[1].trim())
        assertEquals("1", m.groupValues[2].trimStart('0'))
        assertEquals("02", m.groupValues[3])
    }

    @Test fun drmEntriesAreFlagged() {
        val (_, e) = parse()
        val drm = e.last()
        assertTrue(drm.drm)
        assertTrue(drm.isDash)
        assertFalse(e[0].drm)
    }
}
