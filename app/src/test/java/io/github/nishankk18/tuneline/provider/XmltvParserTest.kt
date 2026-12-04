package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.provider.epg.EpgChannelMatcher
import io.github.nishankk18.tuneline.provider.epg.EpgWindow
import io.github.nishankk18.tuneline.provider.epg.XmltvImporter
import io.github.nishankk18.tuneline.provider.epg.XmltvParser
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class XmltvParserTest {
    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <channel id="BBC1.uk"><display-name>BBC One</display-name></channel>
          <channel id="sky.sports.uk"><display-name lang="en">Sky Sports Main Event</display-name></channel>
          <channel id="unknown"><display-name>Nobody Watches</display-name></channel>
          <programme start="20260101120000 +0100" stop="20260101130000 +0100" channel="BBC1.uk">
            <title>News &amp; Weather</title><desc>Headlines.</desc>
          </programme>
          <programme start="20260101130000 +0100" channel="BBC1.uk"><title>No stop</title></programme>
          <programme start="20260101140000 +0100" stop="20260101150000 +0100" channel="BBC1.uk"><title>After</title></programme>
          <programme start="20260101120000" stop="20260101140000" channel="sky.sports.uk"><title>Football</title></programme>
          <programme start="20260101120000" stop="20260101140000" channel="unknown"><title>Dropped</title></programme>
        </tv>
    """.trimIndent()

    private fun channel(key: String, name: String, epgId: String?) =
        ChannelEntity(1, key, "c", 1, name, null, epgId, "url", sort = 0)

    @Test fun parsesTimesWithOffsets() {
        assertEquals(1767265200L, XmltvParser.parseXmltvTime("20260101120000 +0100"))
        assertEquals(1767268800L, XmltvParser.parseXmltvTime("20260101120000"))
        assertEquals(1767268800L, XmltvParser.parseXmltvTime("202601011200 +0000"))
        assertEquals(1767286800L, XmltvParser.parseXmltvTime("20260101120000 -0500"))
        assertNull(XmltvParser.parseXmltvTime("garbage"))
    }

    private suspend fun run(channels: List<ChannelEntity>, window: EpgWindow): Pair<List<ProgrammeEntity>, Map<String, String>> {
        val out = mutableListOf<ProgrammeEntity>()
        val map = HashMap<String, String>()
        val importer = XmltvImporter(OkHttpClient()) { KXmlParser() }
        val gz = ByteArrayOutputStream().also { GZIPOutputStream(it).use { z -> z.write(xml.toByteArray()) } }.toByteArray()
        importer.importStream(
            ByteArrayInputStream(gz), 1, channels,
            object : EpgSink { override suspend fun programmes(batch: List<ProgrammeEntity>) { out += batch } },
            gen = 3, window = window, shiftMinutes = 0, guideMap = map,
        )
        return out to map
    }

    // 2026-01-01 11:00 UTC: everything in the fixture is "upcoming".
    private val early = EpgWindow(nowSec = 1767265200L - 3600, futureDays = 7, maxPastDays = 7)

    @Test fun importsMatchedChannels_byIdAndByName_andFixesMissingStop() = runTest {
        val channels = listOf(
            channel("k1", "BBC One HD", "bbc1.uk"),            // id match, case-insensitive
            channel("k1b", "BBC One SD", "BBC1.uk"),           // a copy sharing the same guide
            channel("k2", "UK: Sky Sports Main Event FHD", null), // name match after normalising
        )
        val (out, map) = run(channels, early)
        val bbc = out.filter { it.channelKey == "x:bbc1.uk" }.sortedBy { it.start }
        assertEquals(listOf("News & Weather", "No stop", "After"), bbc.map { it.title })
        assertEquals("Headlines.", bbc[0].description)
        assertEquals(bbc[2].start, bbc[1].end) // missing stop borrowed from the next start
        // Stored once, shared by both BBC channels.
        assertEquals("x:bbc1.uk", map["k1"])
        assertEquals("x:bbc1.uk", map["k1b"])
        assertEquals("x:sky.sports.uk", map["k2"])
        assertEquals(1, out.count { it.channelKey == "x:sky.sports.uk" })
        assertTrue(out.none { it.title == "Dropped" })
        assertTrue(out.all { it.gen == 3 })
    }

    @Test fun historyIsKeptOnlyForCatchupChannels() = runTest {
        // "Now" is 2026-01-01 16:00 UTC: the BBC programmes (11:00–14:00 UTC) are in the past.
        val late = EpgWindow(nowSec = 1767283200L, futureDays = 2, maxPastDays = 7, defaultPastSec = 3600)
        val (noArchive, _) = run(listOf(channel("k1", "BBC One", "bbc1.uk")), late)
        assertTrue(noArchive.none { it.channelKey == "x:bbc1.uk" })
        val withArchive = ChannelEntity(1, "k1", "c", 1, "BBC One", null, "bbc1.uk", "url", archiveDays = 2, sort = 0)
        val (archived, _) = run(listOf(withArchive), late)
        assertEquals(3, archived.count { it.channelKey == "x:bbc1.uk" })
    }

    @Test fun nameNormalisation() {
        assertEquals("bbcone", EpgChannelMatcher.normalizeName("UK: BBC One HD"))
        assertEquals("bbcone", EpgChannelMatcher.normalizeName("BBC One (1080p)"))
        assertEquals("skysportsmainevent", EpgChannelMatcher.normalizeName("Sky Sports Main Event FHD"))
    }
}
