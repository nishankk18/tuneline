package io.github.nishankk18.tuneline.core.util

import java.io.BufferedInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

private fun digest(alg: String, s: String): String =
    MessageDigest.getInstance(alg).digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

fun md5Hex(s: String) = digest("MD5", s)
fun sha1Hex(s: String) = digest("SHA-1", s)
fun sha256Hex(s: String) = digest("SHA-256", s)

/** Wraps [input] in a GZIP decoder when it starts with the gzip magic bytes. */
fun maybeGunzip(input: InputStream): InputStream {
    val buffered = if (input.markSupported()) input else BufferedInputStream(input, 64 * 1024)
    buffered.mark(2)
    val b1 = buffered.read()
    val b2 = buffered.read()
    buffered.reset()
    return if (b1 == 0x1f && b2 == 0x8b) BufferedInputStream(GZIPInputStream(buffered, 64 * 1024), 64 * 1024) else buffered
}
