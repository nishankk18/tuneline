package io.github.nishankk18.tuneline

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android compiles regexes with ICU, which rejects a literal "{" or "}" that the JVM (and so every
 * other unit test) accepts — that crashed the app twice. Scan every Regex literal in the app.
 */
class RegexIcuSafetyTest {
    private val literal = Regex(""""Regex\("{3}(.*?)"{3}|Regex\("((?:[^"\\]|\\.)*)"""")
    private val quantifier = Regex("""\{\d+(,\d*)?\}""")

    @Test
    fun noUnescapedBracesInRegexLiterals() {
        val problems = mutableListOf<String>()
        var scanned = 0
        File("src/main/java").walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            literal.findAll(file.readText()).forEach { m ->
                val raw = m.groupValues[1].ifEmpty { null }
                val pattern = raw ?: m.groupValues[2].replace("\\\\", "\\")
                scanned++
                firstUnsafeBrace(pattern)?.let { problems += "${file.name}: $pattern (at $it)" }
            }
        }
        assertTrue("found only $scanned regex literals; the scanner is broken", scanned > 15)
        assertTrue("Escape literal braces for Android's ICU regex:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private fun firstUnsafeBrace(p: String): Int? {
        var i = 0
        while (i < p.length) {
            when (p[i]) {
                '\\' -> {
                    // \p{L} / \P{L} property names are fine; skip any other escape pair.
                    i = if (i + 2 < p.length && (p[i + 1] == 'p' || p[i + 1] == 'P') && p[i + 2] == '{') p.indexOf('}', i) + 1 else i + 2
                    continue
                }
                '{' -> {
                    val q = quantifier.matchAt(p, i) ?: return i
                    i += q.value.length
                    continue
                }
                '}' -> return i
            }
            i++
        }
        return null
    }
}
