package io.github.nishankk18.tuneline.data.repo

import io.github.nishankk18.tuneline.provider.stalker.StalkerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPatternTest {
    /** SQLite LIKE semantics for the patterns we build: % = any run, case-insensitive ASCII. */
    private fun like(pattern: String, name: String): Boolean {
        val regex = pattern.split("%").joinToString(".*") { Regex.escape(it) }
        return Regex(regex, RegexOption.IGNORE_CASE).matches(name)
    }

    @Test
    fun wordsMatchAcrossPunctuationAndSpacing() {
        val p = SearchPattern("spider man")
        assertEquals("%spider%man%", p.contains)
        assertTrue(like(p.contains, "Spider-Man: No Way Home (2021)"))
        assertTrue(like(p.contains, "EN | Spider Man"))
        assertTrue(!like(p.contains, "Man of Steel"))
    }

    @Test
    fun prefixRanksTitlesThatStartWithTheQuery() {
        val p = SearchPattern("  The  Office ")
        assertEquals("The%Office%", p.prefix)
        assertTrue(like(p.prefix, "The Office (US)"))
        assertTrue(!like(p.prefix, "EN - The Office"))
    }

    @Test
    fun likeWildcardsInInputAreTreatedAsSeparators() {
        val p = SearchPattern("100%_sure")
        assertEquals("%100%sure%", p.contains)
        assertTrue(SearchPattern(" -- ").isEmpty)
    }

    @Test
    fun indicVowelSignsStayInsideWords() {
        // "किसान" = क ि स ा न; the vowel signs are combining marks, not separators.
        assertEquals("%किसान%", SearchPattern("किसान").contains)
    }

    @Test
    fun generatedMacsAreValidMagMacs() {
        repeat(50) {
            val mac = StalkerIdentity.randomMac()
            assertTrue(mac, mac.startsWith("00:1A:79:") && StalkerIdentity.isValidMac(mac))
        }
    }
}
