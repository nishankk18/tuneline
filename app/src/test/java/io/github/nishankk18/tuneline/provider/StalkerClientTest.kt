package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.provider.stalker.StalkerClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StalkerClientTest {
    private val playlist = PlaylistEntity(id = 7, name = "Portal", type = PlaylistType.STALKER, url = "http://portal.test:8080/c/", mac = "00:1A:79:12:34:56")

    /** A portal that only lives at /stalker_portal/server/load.php and expires the first token after the first data call. */
    private fun portal(): FakeServer {
        var tokens = 0
        var expiredOnce = false
        return FakeServer { req ->
            val path = req.url.encodedPath
            if (path != "/stalker_portal/server/load.php") return@FakeServer 404 to "not here"
            val q = { k: String -> req.url.queryParameter(k) }
            val auth = req.header("Authorization")
            when ("${q("type")}/${q("action")}") {
                "stb/handshake" -> 200 to """{"js":{"token":"T${++tokens}"}}"""
                "stb/get_profile" -> 200 to """{"js":{"id":"1","status":0,"watchdog_timeout":60}}"""
                "account_info/get_main_info" -> 200 to """{"js":{"phone":"December 31, 2026","fname":"Me"}}"""
                "itv/get_genres" -> {
                    if (!expiredOnce && auth == "Bearer T1") { expiredOnce = true; 200 to "Authorization failed." }
                    else 200 to """{"js":[{"id":"*","title":"All"},{"id":"10","title":"News"},{"id":"99","title":"Adult","censored":"1"}]}"""
                }
                "itv/get_all_channels" -> 200 to """{"js":{"data":[
                    {"id":"501","name":"News 24","number":"1","cmd":"ffmpeg http://localhost/ch/501","logo":"501.png","tv_genre_id":"10","xmltv_id":"news24","tv_archive":"1","tv_archive_duration":"72"},
                    {"id":"502","name":"Late Night","number":2,"cmd":"ffmpeg http://localhost/ch/502","logo":"","tv_genre_id":"99","tv_archive":0}
                ]}}"""
                "vod/get_categories" -> 200 to """{"js":[{"id":"3","title":"Films"}]}"""
                "series/get_categories" -> 200 to """{"js":[]}"""
                "itv/create_link" -> 200 to """{"js":{"id":"x","cmd":"ffmpeg http://cdn.test/live/501.ts?play_token=abc"}}"""
                "tv_archive/create_link" -> 200 to """{"js":{"cmd":"auto http://cdn.test/archive/777.mpg"}}"""
                "vod/get_ordered_list" -> 200 to """{"js":{"total_items":30,"max_page_items":14,"data":[
                    {"id":"m1","name":"A Movie","cmd":"/media/m1.mpg","screenshot_uri":"/stalker_portal/screenshots/m1.jpg","year":"2020","rating_imdb":"7.1"},
                    {"id":"s1","name":"A Show","cmd":"/media/s1.mpg","is_series":"1","series":[1,2,3]}
                ]}}"""
                else -> 200 to """{"js":null}"""
            }
        }
    }

    @Test fun discovers_authenticates_reauthenticates_andSyncs() = runTest {
        val server = portal()
        val client = StalkerClient(playlist, server.client())
        val account = client.login()
        assertEquals("December 31, 2026", account.expires)

        val sink = RecordingSink()
        client.syncCatalog(sink, gen = 5)

        // Genre list survived an expired token via one transparent re-handshake.
        assertEquals(listOf("10", "99"), sink.categories[ContentType.LIVE]!!.map { it.id })
        assertTrue(sink.categories[ContentType.LIVE]!!.first { it.id == "99" }.adult)
        assertEquals(2, server.requests.count { it.url.queryParameter("action") == "handshake" && it.url.encodedPath.endsWith("load.php") })

        val news = sink.channels.first { it.key == "501" }
        assertEquals(3, news.archiveDays) // 72 hours
        assertEquals("http://portal.test:8080/stalker_portal/misc/logos/320/501.png", news.logo)
        assertEquals("news24", news.epgId)
        assertTrue(sink.channels.first { it.key == "502" }.adult)

        // Every request carries the MAG identity.
        val last = server.requests.last()
        assertTrue(last.header("User-Agent")!!.contains("MAG200"))
        assertTrue(last.header("Cookie")!!.contains("mac=00%3A1A%3A79%3A12%3A34%3A56"))
        assertEquals("http://portal.test:8080/stalker_portal/c/", last.header("Referer"))
    }

    @Test fun createLinkStripsPrefix_andCatchupUsesProgrammeId() = runTest {
        val client = StalkerClient(playlist, portal().client())
        val sink = RecordingSink()
        client.syncCatalog(sink, 1)
        val ch = sink.channels.first { it.key == "501" }
        assertEquals("http://cdn.test/live/501.ts?play_token=abc", client.resolveLive(ch).url)
        val prog = io.github.nishankk18.tuneline.data.db.ProgrammeEntity(playlistId = 7, channelKey = "501", start = 1, end = 2, title = "t", extId = "777")
        assertEquals("http://cdn.test/archive/777.mpg", client.resolveCatchup(ch, prog)!!.url)
    }

    @Test fun vodPaging_andSeriesInsideVod() = runTest {
        val client = StalkerClient(playlist, portal().client())
        client.login()
        val page = client.vodPage("3", 1, null)
        assertTrue(page.hasMore)
        assertEquals("http://portal.test:8080/stalker_portal/screenshots/m1.jpg", page.items[0].poster)
        assertEquals(StalkerClient.SERIES_IN_VOD, page.items[1].container)
        val show = io.github.nishankk18.tuneline.data.db.SeriesEntity(7, "s1", StalkerClient.SERIES_IN_VOD, "A Show", null, streamRef = "/media/s1.mpg")
        val details = client.seriesDetails(show, 0)
        assertEquals(listOf(1, 2, 3), details.episodes.map { it.episode })
    }
}
