package io.github.nishankk18.tuneline.data.meta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkTest {
    @Test
    fun backdropsUseTmdbOriginal() {
        assertEquals("https://image.tmdb.org/t/p/original/abc.jpg", Artwork.backdrop("https://image.tmdb.org/t/p/w1280/abc.jpg"))
        assertEquals("http://image.tmdb.org/t/p/original/abc.jpg", Artwork.backdrop("http://image.tmdb.org/t/p/w780/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/original/abc.jpg", Artwork.backdrop("https://image.tmdb.org/t/p/original/abc.jpg"))
        assertEquals("http://provider.tv/images/abc.jpg", Artwork.backdrop("http://provider.tv/images/abc.jpg"))
        assertNull(Artwork.backdrop(null))
    }

    @Test
    fun postersGoUpTo780() {
        assertEquals("https://image.tmdb.org/t/p/w780/p.jpg", Artwork.poster("https://image.tmdb.org/t/p/w500/p.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w780/p.jpg", Artwork.poster("https://image.tmdb.org/t/p/w600_and_h900_bestv2/p.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w780/p.jpg", Artwork.poster("https://image.tmdb.org/t/p/w780/p.jpg"))
        assertEquals("https://image.tmdb.org/t/p/original/p.jpg", Artwork.poster("https://image.tmdb.org/t/p/original/p.jpg"))
        assertEquals("http://provider.tv/p.jpg", Artwork.poster("http://provider.tv/p.jpg"))
    }
}
