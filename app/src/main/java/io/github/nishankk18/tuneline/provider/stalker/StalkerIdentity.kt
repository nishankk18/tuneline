package io.github.nishankk18.tuneline.provider.stalker

import io.github.nishankk18.tuneline.core.util.md5Hex
import io.github.nishankk18.tuneline.core.util.sha1Hex
import io.github.nishankk18.tuneline.core.util.sha256Hex

/**
 * The values a MAG box reports about itself. Derived from the MAC the same way common STB
 * emulators do; every field can be overridden when a portal is bound to specific values.
 */
data class StalkerIdentity(
    val mac: String,
    val serial: String,
    val deviceId: String,
    val deviceId2: String,
    val signature: String,
    val hwVersion2: String,
) {
    companion object {
        private val MAC_RE = Regex("""^([0-9A-F]{2}:){5}[0-9A-F]{2}$""")

        fun normalizeMac(raw: String): String {
            val hex = raw.uppercase().filter { it.isDigit() || it in 'A'..'F' }
            return if (hex.length == 12) hex.chunked(2).joinToString(":") else raw.trim().uppercase()
        }

        fun isValidMac(raw: String) = MAC_RE.matches(normalizeMac(raw))

        /** The box model this app reports to portals. */
        const val MODEL = "MAG250"

        /** A MAC in Infomir's MAG range (00:1A:79), the kind STB emulators generate. */
        fun randomMac(random: java.util.Random = java.security.SecureRandom()): String =
            "00:1A:79:" + (1..3).joinToString(":") { "%02X".format(random.nextInt(256)) }

        fun derive(
            macRaw: String,
            serial: String = "",
            deviceId: String = "",
            deviceId2: String = "",
            signature: String = "",
        ): StalkerIdentity {
            val mac = normalizeMac(macRaw)
            val sn = serial.ifBlank { md5Hex(mac).uppercase().take(13) }
            val id1 = deviceId.ifBlank { sha256Hex(mac).uppercase() }
            val id2 = deviceId2.ifBlank { id1 }
            val sig = signature.ifBlank { sha256Hex(sn + mac).uppercase() }
            return StalkerIdentity(mac, sn, id1, id2, sig, sha1Hex(mac))
        }
    }
}

/** Turns whatever the user typed into the list of API endpoints to probe, most likely first. */
object PortalDiscovery {
    fun candidates(input: String): List<String> {
        var u = input.trim()
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) u = "http://$u"
        u = u.substringBefore('#').substringBefore('?')
        if (u.endsWith("/portal.php") || u.endsWith("/load.php")) return listOf(u)
        u = u.trimEnd('/')
        u = u.removeSuffix("/index.html").trimEnd('/')
        if (u.endsWith("/c")) u = u.removeSuffix("/c")
        return if (u.endsWith("/stalker_portal")) {
            val root = u.removeSuffix("/stalker_portal")
            listOf("$u/server/load.php", "$root/portal.php")
        } else {
            listOf("$u/portal.php", "$u/stalker_portal/server/load.php", "$u/server/load.php")
        }
    }

    /** The portal UI URL a real box would have loaded; sent as Referer. */
    fun refererFor(api: String): String = when {
        api.endsWith("/stalker_portal/server/load.php") -> api.removeSuffix("server/load.php") + "c/"
        api.endsWith("/server/load.php") -> api.removeSuffix("server/load.php") + "c/"
        else -> api.substringBeforeLast('/') + "/c/"
    }

    /** Base used to resolve relative logo / poster paths. */
    fun assetBase(api: String): String = when {
        api.endsWith("/server/load.php") -> api.removeSuffix("server/load.php")
        else -> api.substringBeforeLast('/') + "/"
    }
}

/** Strips the player prefix ("ffmpeg ", "auto ", "ffrt "...) from a Stalker cmd and returns the URL. */
fun extractStreamUrl(cmd: String?): String? {
    if (cmd.isNullOrBlank()) return null
    val parts = cmd.trim().split(Regex("\\s+"))
    return parts.lastOrNull { it.contains("://") } ?: parts.lastOrNull()?.takeIf { it.isNotBlank() }
}
