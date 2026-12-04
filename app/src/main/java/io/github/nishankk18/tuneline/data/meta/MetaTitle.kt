package io.github.nishankk18.tuneline.data.meta

/**
 * Provider titles carry tags for language, quality and year ("4K-EN | Dune: Part Two (2024)",
 * "Batman Returns - 1992", "Verity (2026) [MULTI-SUB]"). Online databases want the bare title
 * and the year separately.
 */
object MetaTitle {
    data class Parsed(val title: String, val year: String?)

    // Only known tags are stripped from the front, so titles like "M3GAN - ..." survive.
    private val TAGS = setOf(
        "EN", "ENG", "US", "UK", "CA", "AU", "IN", "IND", "HI", "HIN", "HINDI", "TA", "TAM", "TE", "TEL",
        "ML", "MAL", "KN", "KAN", "MR", "BN", "BEN", "PA", "PUN", "GU", "UR", "AR", "ARA", "FR", "FRE",
        "DE", "GER", "ES", "SPA", "IT", "PT", "BR", "TR", "NL", "PL", "RU", "PK", "BD", "LK", "NP",
        "MULTI", "SUB", "DUB", "4K", "UHD", "FHD", "HD", "SD", "HEVC", "NF", "AMZ", "DSNP", "HS", "VOD",
    )
    private val LEADING = Regex("""^\s*\|?\s*([A-Za-z0-9]+(?:[-+][A-Za-z0-9]+)*)\s*\|?\s*[|:\-–]\s+""")
    // Android's ICU regex rejects an unescaped "}" or "]" that the JVM accepts; escape every literal one.
    private val BRACKETS = Regex("""\[[^\]]*\]|\{[^\}]*\}""")
    private val YEAR_PARENS = Regex("""\((19\d{2}|20\d{2})\)""")
    private val YEAR_TRAILING = Regex("""[\s\-–|]+(19\d{2}|20\d{2})\s*$""")
    private val QUALITY_TAIL = Regex("""(?i)[\s\-|]+(4K|UHD|FHD|HD|SD|HEVC|H\.?26[45]|2160p|1080p|720p|HDR)\b.*$""")
    private val PARENS = Regex("""\([^)]*\)""")
    private val SPACES = Regex("""\s+""")

    fun parse(raw: String): Parsed {
        var s = BRACKETS.replace(raw, " ")
        repeat(2) {
            val m = LEADING.find(s) ?: return@repeat
            val parts = m.groupValues[1].uppercase().split('-', '+')
            if (parts.all { it in TAGS }) s = s.substring(m.range.last + 1)
        }
        var year: String? = null
        YEAR_PARENS.find(s)?.let { year = it.groupValues[1]; s = s.removeRange(it.range) }
        if (year == null) YEAR_TRAILING.find(s)?.let { year = it.groupValues[1]; s = s.removeRange(it.range) }
        s = QUALITY_TAIL.replace(s, "")
        s = PARENS.replace(s, " ")
        s = SPACES.replace(s, " ").trim().trim('-', '–', '|', ':', ' ')
        return Parsed(s.ifEmpty { raw.trim() }, year)
    }

    /**
     * Loose equality for matching search results: case, punctuation and a leading "the" don't
     * matter, and a small extra word is tolerated ("Office US" ~ "Office"), but "Batman" is not
     * "Batman Returns".
     */
    fun sameTitle(a: String, b: String): Boolean {
        val na = key(a)
        val nb = key(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        val (short, long) = if (na.length <= nb.length) na to nb else nb to na
        return long.contains(short) && short.length >= 0.8 * long.length
    }

    /** Lookup key for exact title matching: letters and digits only, lowercased, no leading "the". */
    fun key(title: String): String =
        title.lowercase().replace(NON_WORD, " ").trim().removePrefix("the ").replace(" ", "")

    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
}
