package io.github.nishankk18.tuneline.data.meta

import io.github.nishankk18.tuneline.data.db.ProgressEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.repo.WatchState
import io.github.nishankk18.tuneline.data.repo.seriesWatch
import io.github.nishankk18.tuneline.data.repo.watchState
import io.github.nishankk18.tuneline.provider.VodDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaTitleTest {
    private fun parse(s: String) = MetaTitle.parse(s).let { it.title to it.year }

    @Test
    fun stripsProviderTagsAndPullsOutTheYear() {
        assertEquals("Batman Returns" to "1992", parse("Batman Returns - 1992"))
        assertEquals("Doing Life" to "2026", parse("Doing Life (2026)"))
        assertEquals("The Office" to null, parse("EN - The Office (US)"))
        assertEquals("Dune: Part Two" to "2024", parse("4K-EN | Dune: Part Two (2024)"))
        assertEquals("Verity" to "2026", parse("Verity (2026) [MULTI-SUB]"))
        assertEquals("The Apothecary Diaries" to "2023", parse("The Apothecary Diaries (2023) [ENG]"))
        assertEquals("Best of New Release 1" to null, parse("EN: Best of New Release 1 FHD"))
    }

    @Test
    fun keepsTitlesThatOnlyLookLikeTags() {
        assertEquals("M3GAN 2.0" to "2025", parse("M3GAN 2.0 - 2025"))
        assertEquals("1917" to "2019", parse("1917 (2019)"))
    }

    @Test
    fun titleMatchingIgnoresCaseArticlesAndPunctuation() {
        assertTrue(MetaTitle.sameTitle("The Office", "office"))
        assertTrue(MetaTitle.sameTitle("Spider-Man: No Way Home", "Spider Man No Way Home"))
        assertFalse(MetaTitle.sameTitle("Dune", "Dunkirk"))
        assertFalse(MetaTitle.sameTitle("The Batman", "Batman Returns"))
    }

    @Test
    fun onlineInfoOnlyFillsGaps() {
        val provider = VodDetails(plot = "From the provider", rating = "0")
        val online = VodDetails(plot = "From TMDB", cast = "A, B", rating = "7.4", source = "TMDB")
        val merged = provider.withOnline(online)!!
        assertEquals("From the provider", merged.plot)
        assertEquals("A, B", merged.cast)
        assertEquals("7.4", merged.rating)
        assertEquals("TMDB", merged.source)
        val complete = VodDetails(plot = "p", cast = "c", backdrop = "b", rating = "6.0")
        // Providers never have cast photos, so even complete provider info asks once.
        assertTrue(complete.needsOnline())
        assertFalse(complete.copy(people = listOf(io.github.nishankk18.tuneline.provider.CastMember("c"))).needsOnline())
    }

    @Test
    fun watchStatesForMoviesAndSeries() {
        fun prog(key: String, pos: Long, dur: Long, at: Long = 0) = ProgressEntity(1, ContentType.SERIES, key, "Show · S1E1", null, pos, dur, at)
        assertEquals(WatchState.NONE, prog("m", 10_000, 6_000_000).watchState())
        assertEquals(WatchState.IN_PROGRESS, prog("m", 600_000, 6_000_000).watchState())
        assertEquals(WatchState.WATCHED, prog("m", 5_800_000, 6_000_000).watchState())

        val progress = listOf(prog("s1/e1", 2_000_000, 2_000_000, 1), prog("s1/e2", 2_000_000, 2_000_000, 2), prog("s2/e1", 500_000, 2_000_000, 3))
        val watch = seriesWatch(progress, mapOf("s1" to 2, "s2" to 8))
        assertEquals(WatchState.WATCHED, watch["s1"]?.state)
        assertEquals(WatchState.IN_PROGRESS, watch["s2"]?.state)
        assertEquals("s1/e2", watch["s1"]?.latest?.itemKey)
    }
}
