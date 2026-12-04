package io.github.nishankk18.tuneline.data.repo

import io.github.nishankk18.tuneline.data.db.ProgressEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.core.util.LenientJson
import io.github.nishankk18.tuneline.data.db.CatalogTitle
import io.github.nishankk18.tuneline.data.meta.DiscoverItem
import io.github.nishankk18.tuneline.data.meta.MetaParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomMatcherTest {
    private val index = RandomMatcher.buildIndex(
        listOf(
            CatalogTitle("10", "Drishyam 2 (2022) [Hindi]", null),
            CatalogTitle("11", "EN - Stree 2", "2024"),
            CatalogTitle("12", "Stree 2 - 2018", null), // same name, wrong year
            CatalogTitle("13", "4K-EN | Dune: Part Two (2024)", null),
        ),
    )

    @Test
    fun matchesByCleanTitleAndYear() {
        assertEquals("10", RandomMatcher.match(DiscoverItem("Drishyam 2", null, "2022", "7.5", "hi"), index)?.id)
        assertEquals("11", RandomMatcher.match(DiscoverItem("Stree 2", null, "2024", null, "hi"), index)?.id)
        assertEquals("13", RandomMatcher.match(DiscoverItem("Dune: Part Two", null, "2025", null, "en"), index)?.id)
        assertNull(RandomMatcher.match(DiscoverItem("Stree 2", null, "2030", null, "hi"), index))
        assertNull(RandomMatcher.match(DiscoverItem("Not In Catalog", null, "2022", null, "en"), index))
    }

    @Test
    fun skipsWhatYouveWatchedOrStarted() {
        fun row(key: String, type: ContentType, pos: Long, dur: Long) = ProgressEntity(1, type, key, key, null, pos, dur)
        val movies = listOf(
            row("finished", ContentType.VOD, 95 * 60_000, 100 * 60_000),
            row("started", ContentType.VOD, 20 * 60_000, 100 * 60_000),
            // Opened for a few seconds: not started (no Continue tag either).
            row("peeked", ContentType.VOD, 10_000, 100 * 60_000),
        )
        assertEquals(setOf("m:finished", "m:started"), RandomMatcher.seenKeys(movies, series = false))
        val episodes = listOf(
            row("77/1", ContentType.SERIES, 40 * 60_000, 42 * 60_000),
            row("77/2", ContentType.SERIES, 5_000, 42 * 60_000),
            row("88/1", ContentType.SERIES, 5_000, 42 * 60_000),
        )
        // Any started episode counts for its series.
        assertEquals(setOf("s:77"), RandomMatcher.seenKeys(episodes, series = true))
    }

    @Test
    fun picksAreSpreadAcrossLanguages() {
        val items = listOf("en1", "en2", "en3", "en4", "hi1", "te1")
        val picked = RandomMatcher.mixLanguages(items, 3) { it.take(2) }
        assertEquals(3, picked.size)
        assertEquals(setOf("en", "hi", "te"), picked.map { it.take(2) }.toSet())
    }

    @Test
    fun discoverPageParsesTitlesYearsAndRatings() {
        val json = LenientJson.parseToJsonElement(javaClass.getResourceAsStream("/fixtures/tmdb_discover_hi.json")!!.bufferedReader().readText())
        val page = MetaParsers.discoverPage(json, "movie")!!
        assertEquals(500, page.totalPages) // TMDB serves at most 500 pages
        assertEquals(3, page.items.size)
        assertEquals(DiscoverItem("Drishyam 2", "दृश्यम 2", "2022", "7.5", "hi"), page.items[0])
        assertNull(page.items[2].year)
        assertNull(page.items[2].rating)
        assertTrue(RANDOM_GENRES.first { it.label == "Romance" }.availableFor(series = false))
        assertTrue(!RANDOM_GENRES.first { it.label == "Romance" }.availableFor(series = true))
    }
}
