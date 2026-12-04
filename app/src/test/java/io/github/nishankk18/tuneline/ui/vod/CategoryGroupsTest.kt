package io.github.nishankk18.tuneline.ui.vod

import io.github.nishankk18.tuneline.ui.vod.CategoryGroups.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryGroupsTest {
    private fun parsed(name: String, series: Boolean = false) =
        CategoryGroups.parse(name, series).let { Triple(it.kind, it.language, it.label) }

    /** The "Test" playlist's real category names (132 movie, 121 series), as the app logged them. */
    private val real: Map<String, List<String>> by lazy {
        javaClass.getResourceAsStream("/fixtures/categories_test_playlist.txt")!!.bufferedReader().readLines()
            .filter { it.isNotBlank() }
            .groupBy({ it.substringBefore(": ") }, { it.substringAfter(": ") })
    }

    private fun realGroups(type: String) =
        CategoryGroups.build(real.getValue(type).mapIndexed { i, n -> CategoryGroups.Input("$i", n) }, series = type == "SERIES")

    @Test
    fun realMoviesGroupIntoLanguagesThenTheRest() {
        val groups = realGroups("VOD")
        assertEquals(
            listOf(
                "English", "Hindi", "Pakistani", "Telugu", "Tamil", "Malayalam", "Kannada", "Punjabi", "Bengali",
                "Marathi", "Gujarati", "Multi-language", "Collections", "Kids & family", "Sports", "Genres & more",
            ),
            groups.map { it.title },
        )
        val english = groups.first { it.title == "English" }.entries.map { it.label }
        assertEquals(
            listOf(
                "4K", "Trending", "2026", "2025", "2024", "2023", "2022", "2021", "2020", "2010-2019", "2000-2009", "90s",
                "80s", "Modern", "Classic", "Old is Gold",
            ),
            english,
        )
        // The general "VOD | Hindi" category goes last, as "Other".
        assertEquals("Other", groups.first { it.title == "Hindi" }.entries.last().label)
        val collections = groups.first { it.title == "Collections" }.entries.map { it.label }
        assertTrue(collections.toString(), collections.containsAll(listOf("American Pie", "Scary Movie", "Twilight", "007 James Bond", "Bruce Lee")))
        val genres = groups.first { it.title == "Genres & more" }.entries.map { it.label }
        assertTrue(genres.toString(), genres.containsAll(listOf("TV Movie", "Quran Majeed", "Action", "Science Fiction")))
        assertEquals(132, groups.sumOf { it.entries.size })
    }

    @Test
    fun realSeriesSplitStreamingFromTvNetworks() {
        val groups = realGroups("SERIES")
        val byTitle = groups.associate { g -> g.title to g.entries.map { it.label } }
        // " - Kannada" at the end names the language, whatever comes before it.
        assertTrue(byTitle.getValue("Kannada").toString(), byTitle.getValue("Kannada").containsAll(listOf("SonyLiV", "Netflix", "Star Suvarna")))
        assertEquals(
            listOf("Netflix", "Amazon Prime", "Zee5", "HotStar", "JioCinema", "SonyLiV", "Shemaroo", "ALTBalaji", "MX Player", "Others"),
            byTitle.getValue("Hindi"),
        )
        assertTrue(byTitle.getValue("Streaming services").toString(), byTitle.getValue("Streaming services").containsAll(listOf("Netflix", "Sun NXT", "Apple TV+", "DisneyPlus+", "Youtube", "BBC iPlayer", "Britbox")))
        assertTrue(byTitle.getValue("TV networks").toString(), byTitle.getValue("TV networks").containsAll(listOf("AMC", "BBC", "A&E", "Syndication", "The CW Network", "Abc Family")))
        assertTrue(byTitle.getValue("Kids & family").toString(), byTitle.getValue("Kids & family").containsAll(listOf("Cartoon Network", "Cbeebies")))
        assertEquals(listOf("Espn"), byTitle.getValue("Sports"))
        // Same short label twice: the provider's names instead.
        assertTrue(byTitle.getValue("Genres & more").toString(), byTitle.getValue("Genres & more").containsAll(listOf("Reality", "Reality Shows", "Asian", "Indian Daily Soap")))
        assertTrue("Afrikaans" in byTitle && "Turkish" in byTitle && "Pakistani" in byTitle)
        assertEquals(121, groups.sumOf { it.entries.size })
    }

    @Test
    fun theProvidersOwnNames() {
        assertEquals(Triple(Kind.LANGUAGE, "English", "4K"), parsed("4K VOD | English"))
        assertEquals(Triple(Kind.LANGUAGE, "Hindi", "2022"), parsed("VOD | Hindi 2022"))
        assertEquals(Triple(Kind.LANGUAGE, "Telugu", "2026"), parsed("VOD | Telugu (2026)"))
        assertEquals(Triple(Kind.LANGUAGE, "English", "Modern"), parsed("VOD | Hollywood Modern"))
        assertEquals(Triple(Kind.LANGUAGE, "Pakistani", "Telefilms"), parsed("VOD | Pakistani Telefilms"))
        assertEquals(Triple(Kind.LANGUAGE, "Multi-language", "Other"), parsed("VOD | MultiAudio"))
        assertEquals(Triple(Kind.SPORTS, null, "FIFA World Cup 2026"), parsed("VOD | FIFA World Cup 2026"))
        assertEquals(Triple(Kind.COLLECTIONS, null, "American Pie"), parsed("VOD | American Pie"))
        assertEquals(Triple(Kind.COLLECTIONS, null, "Scary Movie"), parsed("VOD | Scary Movie"))
        assertEquals(Triple(Kind.GENRES, null, "TV Movie"), parsed("VOD | TV Movie"))
        assertEquals(Triple(Kind.LANGUAGE, "Kannada", "SonyLiV"), parsed("Hindi SonyLiV - Kannada", series = true))
        assertEquals(Triple(Kind.LANGUAGE, "Tamil", "Netflix"), parsed("Netflix Series - Tamil", series = true))
        assertEquals(Triple(Kind.LANGUAGE, "Bengali", "Other"), parsed("Bangla TV Series", series = true))
        assertEquals(Triple(Kind.LANGUAGE, "Hindi", "Shemaroo"), parsed("Hindi / Gujrati Shemaroo", series = true))
        assertEquals(Triple(Kind.NETWORKS, null, "AMC"), parsed("AMC Series", series = true))
        assertEquals(Triple(Kind.PLATFORMS, null, "Sun NXT"), parsed("Sun NXT", series = true))
        assertEquals(Triple(Kind.OTHER, null, "Other"), parsed("Other TV Series", series = true))
    }

    @Test
    fun otherProvidersNames() {
        assertEquals(Triple(Kind.LANGUAGE, "English", "Action"), parsed("EN - Action"))
        assertEquals(Triple(Kind.LANGUAGE, "Hindi", "2024"), parsed("[HINDI] Bollywood 2024"))
        assertEquals(Triple(Kind.LANGUAGE, "Hindi", "Hollywood Dubbed"), parsed("VOD | Hollywood Hindi Dubbed"))
        assertEquals(Triple(Kind.LANGUAGE, "English", "2010-2019"), parsed("VOD | ENGLISH 2010-2019"))
        assertEquals(Triple(Kind.LANGUAGE, "Multi-language", "Other"), parsed("VOD | Multi Audio"))
        assertEquals(Triple(Kind.COLLECTIONS, null, "Marvel"), parsed("VOD | Marvel Collection"))
        assertEquals(Triple(Kind.COLLECTIONS, null, "Fast & Furious"), parsed("VOD | Fast & Furious Series"))
        assertEquals(Triple(Kind.COLLECTIONS, null, "The Lord of the Rings"), parsed("The Lord of the Rings Trilogy"))
        assertEquals(Kind.COLLECTIONS, parsed("Hindi | Dhoom Series").first)
        // "IT" could be the film, so short codes count only for clear ones.
        assertEquals(Kind.COLLECTIONS, parsed("VOD | IT").first)
        assertEquals(Triple(Kind.PLATFORMS, null, "Netflix"), parsed("VOD | NETFLIX"))
        assertEquals(Kind.PLATFORMS, parsed("VOD | Disney Plus").first)
        assertEquals(Kind.KIDS, parsed("VOD | Disney Classics").first)
        assertEquals(Triple(Kind.SPORTS, null, "Sports Replays"), parsed("VOD | SPORTS REPLAYS"))
        assertEquals(Triple(Kind.QUALITY, null, "4K"), parsed("4K Movies"))
        assertEquals(Triple(Kind.YEARS, null, "2023"), parsed("Movies 2023"))
        assertEquals(Kind.ADULT, parsed("ADULT | XXX").first)
        // Unrecognised names: a film or a star for movies, a TV network for series.
        assertEquals(Kind.COLLECTIONS, parsed("VOD | Bruce Lee").first)
        assertEquals(Kind.NETWORKS, parsed("Syndication", series = true).first)
    }

    @Test
    fun repeatedLabelsFallBackToTheProvidersNames() {
        val groups = CategoryGroups.build(
            listOf(CategoryGroups.Input("a", "VOD | English 2026"), CategoryGroups.Input("b", "English | 2026")),
        )
        assertEquals(listOf("English 2026", "English · 2026"), groups.single().entries.map { it.label })
    }
}
