package io.github.nishankk18.tuneline.data.repo

/**
 * Turns what the user typed into SQL LIKE patterns that ignore punctuation and spacing between
 * words, so "spider man" finds "Spider-Man: No Way Home" and "EN | Spider Man".
 * Word order still matters, which keeps results tight on catalogs with 50k+ titles.
 */
class SearchPattern(query: String) {
    private val words = query.trim().split(SEPARATORS).filter { it.isNotEmpty() }

    val isEmpty: Boolean get() = words.isEmpty()

    /** Matches the words anywhere in the name, in order. */
    val contains: String = words.joinToString("%", prefix = "%", postfix = "%")

    /** Matches names that start with the first word (ranked first). */
    val prefix: String = words.joinToString("%", postfix = "%")

    private companion object {
        // Letters, combining marks (Indic vowel signs) and digits make up words; LIKE's own
        // wildcards (% and _) are separators, so user input can't inject them.
        val SEPARATORS = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    }
}

const val SEARCH_LIMIT = 100
