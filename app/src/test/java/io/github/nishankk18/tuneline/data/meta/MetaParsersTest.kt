package io.github.nishankk18.tuneline.data.meta

import io.github.nishankk18.tuneline.core.util.LenientJson
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaParsersTest {
    private fun fixture(name: String): JsonElement =
        LenientJson.parseToJsonElement(javaClass.getResourceAsStream("/fixtures/$name")!!.bufferedReader().readText())

    @Test
    fun tvmazeShowFillsPlotCastAndRating() {
        // Recorded from api.tvmaze.com/singlesearch/shows?q=the office&embed=cast (trimmed).
        val d = MetaParsers.tvmazeShow(fixture("tvmaze_office.json"), "The Office", null)!!
        assertTrue(d.plot!!.startsWith("Steve Carell stars in The Office"))
        assertEquals("8.5", d.rating)
        assertEquals("2005", d.year)
        assertEquals("Comedy", d.genre)
        assertEquals(1800, d.durationSec)
        assertTrue(d.cast!!.contains("Rainn Wilson"))
        assertTrue(d.poster!!.startsWith("https://"))
        assertEquals("TVmaze", d.source)
    }

    @Test
    fun tvmazeBestGuessIsRejectedWhenItIsAnotherShow() {
        assertNull(MetaParsers.tvmazeShow(fixture("tvmaze_office.json"), "Parks and Recreation", null))
        assertNull(MetaParsers.tvmazeShow(fixture("tvmaze_office.json"), "The Office", "2001"))
    }

    @Test
    fun tmdbPicksTheRightSearchResult() {
        val search = fixture("tmdb_search_movie.json")
        assertEquals("364", MetaParsers.tmdbPick(search, "movie", "Batman Returns", "1992"))
        assertEquals("364", MetaParsers.tmdbPick(search, "movie", "Batman Returns", null))
        assertEquals("414906", MetaParsers.tmdbPick(search, "movie", "The Batman", "2022"))
        assertNull(MetaParsers.tmdbPick(search, "movie", "Joker", null))
    }

    @Test
    fun tmdbDetailsMapToTheDetailsScreen() {
        val d = MetaParsers.tmdbDetails(fixture("tmdb_movie_364.json"), "movie")!!
        assertEquals("The Penguin teams up with a corrupt businessman.", d.plot)
        assertEquals("6.9", d.rating)
        assertEquals("1992", d.year)
        assertEquals("Action, Fantasy", d.genre)
        assertEquals("Tim Burton", d.director)
        assertEquals("Michael Keaton, Danny DeVito, Michelle Pfeiffer", d.cast)
        assertEquals(126 * 60, d.durationSec)
        assertEquals("https://image.tmdb.org/t/p/w780/jKBjeXM7iBBV9UkUcOXx3m7FSHY.jpg", d.poster)
        assertEquals("https://image.tmdb.org/t/p/original/frDS8A5vIP927KYAxTVVKRIbqZw.jpg", d.backdrop)
        assertEquals("TMDB", d.source)
    }

    @Test
    fun tmdbCastComesWithPhotosAndCharacters() {
        val cast = (1..15).joinToString(",") { """{"name":"Actor $it","character":"Role $it","profile_path":"/p$it.jpg"}""" }
        val json = LenientJson.parseToJsonElement(
            """{"overview":"x","credits":{"cast":[
                {"name":"Lead","character":"Hero","profile_path":"/lead.jpg"},
                {"name":"No Photo","character":""},
                {"name":"Lead","character":"Hero (voice)","profile_path":"/again.jpg"},
                {"name":" "},
                $cast]}}""",
        )
        val people = MetaParsers.tmdbDetails(json, "movie")!!.people
        assertEquals(12, people.size)
        assertEquals(io.github.nishankk18.tuneline.provider.CastMember("Lead", "Hero", "https://image.tmdb.org/t/p/w185/lead.jpg"), people[0])
        // No photo and a blank role are fine; repeats and blank names are dropped.
        assertEquals(io.github.nishankk18.tuneline.provider.CastMember("No Photo", null, null), people[1])
        assertEquals("Actor 1", people[2].name)
    }

    @Test
    fun seriesUseTheWholeRunsCastWithoutRoleNotes() {
        val json = LenientJson.parseToJsonElement(
            """{"name":"The Apothecary Diaries","first_air_date":"2023-10-22","aggregate_credits":{"cast":[
                {"name":"Aoi Yuuki","profile_path":"/a.jpg","roles":[{"character":"Maomao (voice)","episode_count":48}]},
                {"name":"Takeo Otsuka","roles":[{"character":"Jinshi (Voice)"}]}]}}""",
        )
        val d = MetaParsers.tmdbDetails(json, "tv")!!
        assertEquals("Aoi Yuuki, Takeo Otsuka", d.cast)
        assertEquals(io.github.nishankk18.tuneline.provider.CastMember("Aoi Yuuki", "Maomao", "https://image.tmdb.org/t/p/w185/a.jpg"), d.people[0])
        assertEquals("Jinshi", d.people[1].character)
    }

    @Test
    fun tvmazeCastComesWithPhotos() {
        val json = LenientJson.parseToJsonElement(
            """{"name":"The Office","premiered":"2005-03-24","_embedded":{"cast":[
                {"person":{"name":"Steve Carell","image":{"medium":"http://static.tvmaze.com/s.jpg","original":"http://static.tvmaze.com/o.jpg"}},"character":{"name":"Michael Scott"}},
                {"person":{"name":"Rainn Wilson","image":null},"character":{"name":"Dwight Schrute"}}]}}""",
        )
        val people = MetaParsers.tvmazeShow(json, "The Office", null)!!.people
        assertEquals(io.github.nishankk18.tuneline.provider.CastMember("Steve Carell", "Michael Scott", "https://static.tvmaze.com/s.jpg"), people[0])
        assertEquals(io.github.nishankk18.tuneline.provider.CastMember("Rainn Wilson", "Dwight Schrute", null), people[1])
    }

    @Test
    fun castPhotosAlwaysComeFromOnline() {
        val provider = io.github.nishankk18.tuneline.provider.VodDetails(plot = "p", backdrop = "b", cast = "A, B", rating = "7.0")
        // Providers only name the cast, so a details page still asks for the photos.
        assertTrue(provider.needsOnline())
        val online = io.github.nishankk18.tuneline.provider.VodDetails(people = listOf(io.github.nishankk18.tuneline.provider.CastMember("A", null, "https://x/a.jpg")))
        val merged = provider.withOnline(online)!!
        assertEquals("A, B", merged.cast)
        assertEquals(online.people, merged.people)
    }

    @Test
    fun tmdbIgnoresRatingsFromAHandfulOfVotes() {
        val json = LenientJson.parseToJsonElement("""{"overview":"New film","vote_average":10.0,"vote_count":2,"release_date":"2026-01-01"}""")
        val d = MetaParsers.tmdbDetails(json, "movie")!!
        assertNull(d.rating)
        assertEquals("New film", d.plot)
    }
}
