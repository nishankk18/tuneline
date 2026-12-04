package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.provider.m3u.FreeTv
import io.github.nishankk18.tuneline.provider.m3u.M3uClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FreeTvTest {
    private val hindi = """
        #EXTM3U
        #EXTINF:-1 tvg-id="AajTak.in@SD" tvg-logo="https://x/aaj.png" group-title="News",Aaj Tak (720p)
        https://example.com/aajtak/index.m3u8
        #EXTINF:-1 tvg-id="DDNational.in@SD" group-title="Undefined",DD National (576p)
        https://example.com/dd/index.m3u8
        #EXTINF:-1 tvg-id="Pogo.in@SD" group-title="Animation;Kids",Pogo (576p)
        https://example.com/pogo/index.m3u8
    """.trimIndent()

    private val telugu = """
        #EXTM3U x-tvg-url="https://example.com/almost-empty-guide.xml.gz"
        #EXTINF:-1 tvg-id="TV9Telugu.in@SD" group-title="News",TV9 Telugu (720p)
        https://example.com/tv9/index.m3u8
        #EXTINF:-1 tvg-id="DDNational.in@SD" group-title="Undefined",DD National (576p)
        https://example.com/dd/index.m3u8
    """.trimIndent()

    private fun client(hin: Pair<Int, String>, tel: Pair<Int, String>): Pair<M3uClient, FakeServer> {
        val server = FakeServer { req ->
            when (req.url.encodedPath) {
                "/iptv/languages/hin.m3u" -> hin
                "/iptv/languages/tel.m3u" -> tel
                else -> 404 to ""
            }
        }
        val langs = FreeTv.LANGUAGES.filter { it.code in setOf("hin", "tel") }
        return M3uClient(FreeTv.newPlaylist(langs).copy(id = 7), server.client()) to server
    }

    @Test
    fun mergesLanguagesIntoLabelledGroups() = runTest {
        val (c, server) = client(200 to hindi, 200 to telugu)
        val sink = RecordingSink()
        val result = c.syncCatalog(sink, gen = 1)

        assertEquals(listOf("/iptv/languages/hin.m3u", "/iptv/languages/tel.m3u"), server.requests.map { it.url.encodedPath })
        // Languages in order; groups A–Z within each with "Other" last; sort numbers follow.
        val cats = sink.categories[ContentType.LIVE]!!
        assertEquals(listOf("Hindi · Animation", "Hindi · News", "Hindi · Other", "Telugu · News", "Telugu · Other"), cats.map { it.name })
        assertEquals((0..4).toList(), cats.map { it.sort })
        // DD National is in both lists: once per language, with different keys.
        assertEquals(5, sink.channels.size)
        assertEquals(5, sink.channels.map { it.key }.toSet().size)
        // Numbered straight through both lists.
        assertEquals((1..5).toList(), sink.channels.map { it.number })
        assertEquals("Hindi · News", sink.channels.first { it.name == "Aaj Tak (720p)" }.categoryId)
        // The lists' own guide is almost empty, so Free TV asks for none.
        assertNull(result.epgUrl)
    }

    @Test
    fun aFailingLanguageDoesNotStopTheOthersButIsReported() = runTest {
        val (c, _) = client(500 to "", 200 to telugu)
        val sink = RecordingSink()
        // The other languages are saved; the error then stops the sync's cleanup, so the failed
        // language keeps its channels from the last update instead of losing them.
        try {
            c.syncCatalog(sink, gen = 1)
            fail("expected an error")
        } catch (e: java.io.IOException) {
            assertTrue(e.message.orEmpty().contains("Hindi"))
        }
        assertEquals(2, sink.channels.size)
        assertTrue(sink.channels.all { it.categoryId.startsWith("Telugu · ") })
    }

    @Test
    fun failsWhenNoLanguageLoads() = runTest {
        val (c, _) = client(500 to "", 404 to "")
        try {
            c.syncCatalog(RecordingSink(), gen = 1)
            fail("expected an error")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("HTTP"))
        }
    }

    @Test
    fun storesLanguagesInTheAddress() {
        val langs = FreeTv.defaults(setOf("en", "hi", "te"))
        assertEquals(listOf("English", "Hindi", "Telugu"), langs.map { it.name })
        val p = FreeTv.newPlaylist(langs)
        assertEquals("freetv:eng,hin,tel", p.url)
        assertTrue(FreeTv.isFreeTv(p))
        assertEquals(langs, FreeTv.languages(p.url))
        assertEquals("Free TV · English, Hindi, Telugu", FreeTv.describe(p))
        assertEquals(listOf("English"), FreeTv.defaults(emptySet()).map { it.name })
    }
}
