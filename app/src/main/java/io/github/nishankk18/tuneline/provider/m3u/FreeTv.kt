package io.github.nishankk18.tuneline.provider.m3u

import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType

/**
 * Built-in "Free TV" playlist: channels that broadcasters publish openly, as collected by the
 * open-source iptv-org project (one list per language). Stored as an M3U playlist whose address
 * is "freetv:eng,hin,tel"; the M3U client fetches each language's list and merges them, with
 * groups named "Hindi · News", "Telugu · Movies" and so on.
 */
object FreeTv {
    const val SCHEME = "freetv:"
    const val NAME = "Free TV"

    /** [code] is the ISO 639-3 code iptv-org names its lists by; [iso1] matches the app's other language settings. */
    data class Lang(val code: String, val iso1: String, val name: String)

    val LANGUAGES = listOf(
        Lang("eng", "en", "English"), Lang("hin", "hi", "Hindi"), Lang("tel", "te", "Telugu"),
        Lang("tam", "ta", "Tamil"), Lang("mal", "ml", "Malayalam"), Lang("kan", "kn", "Kannada"),
        Lang("mar", "mr", "Marathi"), Lang("ben", "bn", "Bengali"), Lang("pan", "pa", "Punjabi"),
        Lang("guj", "gu", "Gujarati"), Lang("urd", "ur", "Urdu"),
    )

    fun isFreeTv(p: PlaylistEntity?): Boolean = p != null && p.type == PlaylistType.M3U && p.url.startsWith(SCHEME)

    fun url(langs: Collection<Lang>): String = SCHEME + LANGUAGES.filter { it in langs }.joinToString(",") { it.code }

    fun languages(url: String): List<Lang> =
        url.removePrefix(SCHEME).split(',').map { it.trim() }.mapNotNull { c -> LANGUAGES.firstOrNull { it.code == c } }

    /** Default languages from the ISO 639-1 codes the user picked elsewhere (Random), else English. */
    fun defaults(iso1: Set<String>): List<Lang> = LANGUAGES.filter { it.iso1 in iso1 }.ifEmpty { LANGUAGES.take(1) }

    fun sourceUrl(lang: Lang) = "https://iptv-org.github.io/iptv/languages/${lang.code}.m3u"

    fun newPlaylist(langs: Collection<Lang>) = PlaylistEntity(name = NAME, type = PlaylistType.M3U, url = url(langs))

    /** "Hindi · News" from a language and an iptv-org group such as "Animation;Kids" or "Undefined". */
    fun group(language: String, raw: String): String {
        val first = raw.split(';').firstOrNull()?.trim().orEmpty()
        val category = if (first.isBlank() || first.equals("Undefined", ignoreCase = true)) "Other" else first
        return "$language · $category"
    }

    fun describe(p: PlaylistEntity): String = "Free TV · " + languages(p.url).joinToString(", ") { it.name }
}
