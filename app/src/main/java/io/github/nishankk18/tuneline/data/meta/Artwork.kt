package io.github.nishankk18.tuneline.data.meta

/**
 * Sharper artwork for a big 4K screen. TMDB puts the image width in the link
 * (image.tmdb.org/t/p/w1280/abc.jpg), and providers pass those links on too, so the size can be
 * swapped for a bigger one. Other links are left alone.
 */
object Artwork {
    private val TMDB = Regex("^(https?://image\\.tmdb\\.org/t/p/)([^/]+)(/.+)$")

    /** Poster widths below 780 px (including TMDB's w600_and_h900_bestv2 crop). */
    private val SMALL_POSTERS = setOf("w92", "w154", "w185", "w342", "w500", "w600_and_h900_bestv2")

    /** Full-screen backgrounds: TMDB's original (1920 px or 4K) instead of 1280 px. */
    fun backdrop(url: String?): String? = url?.let { swap(it) { size -> if (size == "original") null else "original" } }

    /** Posters shown large (details pages): 780 px wide. */
    fun poster(url: String?): String? = url?.let { swap(it) { size -> if (size in SMALL_POSTERS) "w780" else null } }

    private inline fun swap(url: String, newSize: (String) -> String?): String {
        val m = TMDB.matchEntire(url) ?: return url
        val size = newSize(m.groupValues[2]) ?: return url
        return m.groupValues[1] + size + m.groupValues[3]
    }
}
