package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.provider.xtream.XtreamClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class XtreamClientTest {
    private val playlist = PlaylistEntity(id = 3, name = "XC", type = PlaylistType.XTREAM, url = "http://xc.test:8080", username = "u", password = "p")
    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())

    private fun panel(seriesInfo: String) = FakeServer { req ->
        assertEquals("u", req.url.queryParameter("username"))
        when (req.url.queryParameter("action")) {
            null -> 200 to """{"user_info":{"auth":1,"status":"Active","exp_date":"1798761600","max_connections":"2","active_cons":0},
                               "server_info":{"timezone":"Europe/London","timestamp_now":1767268800,"time_now":"2026-01-01 12:00:00"}}"""
            "get_live_categories" -> 200 to """[{"category_id":"1","category_name":"UK News"},{"category_id":"2","category_name":"XXX"}]"""
            "get_live_streams" -> 200 to """[
                {"num":1,"name":"News","stream_id":101,"stream_icon":"http://i/1.png","epg_channel_id":"news.uk","category_id":"1","tv_archive":1,"tv_archive_duration":"5"},
                {"num":"2","name":"Hot","stream_id":"102","stream_icon":"","epg_channel_id":null,"category_id":"2","tv_archive":0}
            ]"""
            "get_vod_categories" -> 200 to """[{"category_id":"10","category_name":"Movies"}]"""
            "get_vod_streams" -> 200 to """[{"name":"Film (2019)","stream_id":9,"stream_icon":"http://i/f.jpg","rating":"7.5","added":"1700000000","category_id":"10","container_extension":"mkv"}]"""
            "get_series_categories" -> 200 to """[]"""
            "get_series" -> 200 to """{}"""
            "get_series_info" -> 200 to seriesInfo
            "get_short_epg" -> 200 to """{"epg_listings":[{"title":"${b64("Breakfast")}","description":"${b64("Morning news")}","start_timestamp":"1767265200","stop_timestamp":"1767272400"}]}"""
            else -> 404 to ""
        }
    }

    @Test fun syncsCatalog_withMixedTypes_andEmptySections() = runTest {
        val client = XtreamClient(playlist, panel("{}").client())
        val account = client.login()
        assertEquals("Active", account.status)
        assertEquals(2, account.maxConnections)

        val sink = RecordingSink()
        val result = client.syncCatalog(sink, 9)
        assertEquals("http://xc.test:8080/xmltv.php?username=u&password=p", result.epgUrl)
        assertEquals(2, sink.channels.size)
        val news = sink.channels[0]
        assertEquals(5, news.archiveDays)
        assertEquals("news.uk", news.epgId)
        assertNull(sink.channels[1].logo)
        assertTrue(sink.channels[1].adult)
        assertEquals("mkv", sink.vods.single().container)
        assertEquals("2019", sink.vods.single().year)
        assertTrue(sink.series.isEmpty()) // get_series returned {} instead of []
        assertTrue(sink.categories[ContentType.SERIES]!!.isEmpty())
    }

    @Test fun urls_andTimeshiftInServerTimezone() = runTest {
        val client = XtreamClient(playlist, panel("{}").client())
        client.login()
        val sink = RecordingSink()
        client.syncCatalog(sink, 1)
        val ch = sink.channels[0]
        assertEquals("http://xc.test:8080/live/u/p/101.ts", client.resolveLive(ch).url)
        assertEquals("http://xc.test:8080/movie/u/p/9.mkv", client.resolveVod(sink.vods[0]).url)
        // 2026-07-01 12:00 UTC is 13:00 in London (BST); 60 min programme + 2 min padding.
        val prog = ProgrammeEntity(playlistId = 3, channelKey = "101", start = 1782907200, end = 1782910800, title = "x")
        assertEquals("http://xc.test:8080/timeshift/u/p/62/2026-07-01:13-00/101.ts", client.resolveCatchup(ch, prog)!!.url)
    }

    @Test fun shortEpgIsBase64Decoded() = runTest {
        val client = XtreamClient(playlist, panel("{}").client())
        val sink = RecordingSink()
        client.syncCatalog(sink, 1)
        val epg = client.shortEpg(sink.channels[0], 4)
        assertEquals("Breakfast", epg.single().title)
        assertEquals("Morning news", epg.single().description)
    }

    @Test fun seriesInfo_mapAndArrayShapes() = runTest {
        val map = """{"info":{"plot":"Plot","cover":"http://c.jpg","backdrop_path":["http://b.jpg"]},
                      "episodes":{"2":[{"id":"22","episode_num":"1","title":"S2E1","container_extension":"mp4","season":2}],
                                  "1":[{"id":"12","episode_num":2,"title":"S1E2","season":1},{"id":"11","episode_num":1,"title":"S1E1","season":1,"info":{"duration_secs":"1500"}}]}}"""
        val arr = """{"info":{},"episodes":[[{"id":"11","episode_num":1,"season":1}],[{"id":"21","episode_num":1,"season":2}]]}"""
        val show = SeriesEntity(3, "77", "c", "Show", null)

        val d1 = XtreamClient(playlist, panel(map).client()).seriesDetails(show, 0)
        assertEquals(listOf("11", "12", "22"), d1.episodes.map { it.id })
        assertEquals(1500, d1.episodes[0].durationSec)
        assertEquals("http://b.jpg", d1.info.backdrop)

        val d2 = XtreamClient(playlist, panel(arr).client()).seriesDetails(show, 0)
        assertEquals(listOf(1, 2), d2.episodes.map { it.season })
    }
}
