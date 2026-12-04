package io.github.nishankk18.tuneline.data.meta

import android.util.Log
import io.github.nishankk18.tuneline.core.util.LenientJson
import io.github.nishankk18.tuneline.core.util.arr
import io.github.nishankk18.tuneline.core.util.int
import io.github.nishankk18.tuneline.core.util.obj
import io.github.nishankk18.tuneline.core.util.str
import io.github.nishankk18.tuneline.data.prefs.SettingsStore
import io.github.nishankk18.tuneline.provider.CastMember
import io.github.nishankk18.tuneline.provider.VodDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Fills gaps in the provider's movie/series info (plot, cast, director, genres, rating, artwork)
 * from free online databases:
 *  - TMDB for movies and series, when the user has added their own free API key;
 *  - TVmaze for series, which needs no key.
 * Results (including misses) are cached for the session.
 */
class MetadataService(http: OkHttpClient, private val settings: SettingsStore) {
    private val http = http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
    private val cache = object : LinkedHashMap<String, Result>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Result>?) = size > 300
    }

    private data class Result(val details: VodDetails?)

    suspend fun movie(name: String): VodDetails? = lookup("movie|$name") { title, year, key ->
        key?.let { tmdb(it, "movie", title, year) }
    }

    suspend fun series(name: String): VodDetails? = lookup("tv|$name") { title, year, key ->
        key?.let { tmdb(it, "tv", title, year) } ?: tvmaze(title, year)
    }

    fun clear() = synchronized(cache) { cache.clear() }

    suspend fun hasTmdbKey(): Boolean = !settings.current().tmdbKey.isNullOrBlank()

    /**
     * One page of popular, decently rated titles in [language] (ISO 639-1) and [genreId], for the
     * Random picker. Null without a TMDB key or on a network error.
     */
    suspend fun discover(kind: String, language: String, genreId: Int?, page: Int): DiscoverPage? {
        val key = settings.current().tmdbKey?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = tmdbUrl(key, "discover/$kind") {
                    addQueryParameter("with_original_language", language)
                    genreId?.let { addQueryParameter("with_genres", it.toString()) }
                    addQueryParameter("sort_by", "popularity.desc")
                    addQueryParameter("vote_count.gte", if (kind == "movie") "30" else "10")
                    addQueryParameter("include_adult", "false")
                    addQueryParameter("page", page.toString())
                }
                MetaParsers.discoverPage(getJson(url, key), kind)
            }.onFailure { Log.w(TAG, "discover failed: ${it.message}") }.getOrNull()
        }
    }

    private suspend fun lookup(cacheKey: String, fetch: suspend (String, String?, String?) -> VodDetails?): VodDetails? {
        val s = settings.current()
        if (!s.onlineInfo) return null
        val key = s.tmdbKey?.takeIf { it.isNotBlank() }
        val fullKey = "$cacheKey|${key != null}"
        synchronized(cache) { cache[fullKey] }?.let { return it.details }
        val parsed = MetaTitle.parse(cacheKey.substringAfter('|'))
        val result = withContext(Dispatchers.IO) {
            runCatching { fetch(parsed.title, parsed.year, key) }
                .onFailure { Log.w(TAG, "lookup failed for ${parsed.title}: ${it.message}") }
                .getOrNull()
        }
        synchronized(cache) { cache[fullKey] = Result(result) }
        // Title and outcome only (never the key), so a wrong match can be diagnosed with logcat.
        Log.i(TAG, "${parsed.title} (${parsed.year ?: "?"}): ${result?.let { "${it.source}, rating ${it.rating ?: "-"}" } ?: "no match"}")
        return result
    }

    // ---- TMDB (https://developer.themoviedb.org) ----

    private fun tmdb(key: String, kind: String, title: String, year: String?): VodDetails? {
        val search = tmdbUrl(key, "search/$kind") {
            addQueryParameter("query", title)
            addQueryParameter("include_adult", "false")
            year?.let { addQueryParameter(if (kind == "movie") "year" else "first_air_date_year", it) }
        }
        val id = MetaParsers.tmdbPick(getJson(search, key), kind, title, year) ?: return null
        // A series' "credits" only cover its latest season; "aggregate_credits" cover the whole run.
        val credits = if (kind == "tv") "aggregate_credits" else "credits"
        return MetaParsers.tmdbDetails(getJson(tmdbUrl(key, "$kind/$id") { addQueryParameter("append_to_response", credits) }, key), kind)
    }

    private fun tmdbUrl(key: String, path: String, params: HttpUrl.Builder.() -> Unit): HttpUrl =
        "https://api.themoviedb.org/3/$path".toHttpUrl().newBuilder().apply {
            // A v3 "API key" goes in the URL; a v4 "Read Access Token" (a JWT) goes in a header.
            if (!key.isAccessToken()) addQueryParameter("api_key", key)
            addQueryParameter("language", "en-US")
            params()
        }.build()

    private fun String.isAccessToken() = startsWith("eyJ")

    // ---- TVmaze (https://www.tvmaze.com/api), series only, no key ----

    private fun tvmaze(title: String, year: String?): VodDetails? {
        val url = "https://api.tvmaze.com/singlesearch/shows".toHttpUrl().newBuilder()
            .addQueryParameter("q", title)
            .addQueryParameter("embed", "cast")
            .build()
        return MetaParsers.tvmazeShow(getJson(url, null), title, year)
    }

    private fun getJson(url: HttpUrl, tmdbKey: String?): JsonElement? {
        val req = Request.Builder().url(url).header("Accept", "application/json").apply {
            if (tmdbKey != null && tmdbKey.isAccessToken()) header("Authorization", "Bearer $tmdbKey")
        }.build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) {
                if (r.code == 401) Log.w(TAG, "TMDB rejected the API key")
                return null
            }
            return LenientJson.parseToJsonElement(r.body.string())
        }
    }

    private companion object {
        const val TAG = "Meta"
    }
}

data class DiscoverItem(
    val title: String,
    val originalTitle: String?,
    val year: String?,
    val rating: String?,
    val language: String,
)

data class DiscoverPage(val items: List<DiscoverItem>, val totalPages: Int)

/** Response parsing, kept apart from the network so it can be tested with recorded JSON. */
internal object MetaParsers {
    fun discoverPage(json: JsonElement?, kind: String): DiscoverPage? {
        val o = json.obj() ?: return null
        val nameKey = if (kind == "movie") "title" else "name"
        val dateKey = if (kind == "movie") "release_date" else "first_air_date"
        val items = o["results"].arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { r ->
            val title = r.str(nameKey) ?: return@mapNotNull null
            DiscoverItem(
                title = title,
                originalTitle = r.str("original_$nameKey"),
                year = r.str(dateKey)?.take(4),
                rating = r.str("vote_average")?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "%.1f".format(java.util.Locale.US, it) },
                language = r.str("original_language").orEmpty(),
            )
        }
        // TMDB won't serve pages past 500.
        return DiscoverPage(items, (o.int("total_pages") ?: 1).coerceIn(1, 500))
    }

    private const val IMG = "https://image.tmdb.org/t/p"
    private const val MIN_VOTES = 10
    /** Enough to fill the widest cast row. */
    private const val MAX_PEOPLE = 12
    /** "Maomao (voice)" → "Maomao": the note takes room the name needs. */
    private val ROLE_NOTE = Regex("\\s*\\((voice|uncredited)\\)", RegexOption.IGNORE_CASE)

    private fun role(raw: String?): String? = raw?.replace(ROLE_NOTE, "")?.trim()?.takeIf { it.isNotBlank() }

    /** The search result that is really this title (or, failing that, the top hit from the right year). */
    fun tmdbPick(search: JsonElement?, kind: String, title: String, year: String?): String? {
        val results = search.obj()?.get("results").arr().orEmpty().mapNotNull { it.obj() }
        val nameKey = if (kind == "movie") "title" else "name"
        val dateKey = if (kind == "movie") "release_date" else "first_air_date"
        fun sameYear(o: JsonObject) = year == null || o.str(dateKey)?.take(4) == year
        val hit = results.firstOrNull { sameYear(it) && (MetaTitle.sameTitle(it.str(nameKey).orEmpty(), title) || MetaTitle.sameTitle(it.str("original_$nameKey").orEmpty(), title)) }
            ?: results.firstOrNull { MetaTitle.sameTitle(it.str(nameKey).orEmpty(), title) }
            ?: results.firstOrNull()?.takeIf { year != null && it.str(dateKey)?.take(4) == year }
        return hit?.str("id")
    }

    fun tmdbDetails(json: JsonElement?, kind: String): VodDetails? {
        val d = json.obj() ?: return null
        val dateKey = if (kind == "movie") "release_date" else "first_air_date"
        val credits = d["credits"].obj() ?: d["aggregate_credits"].obj()
        val cast = credits?.get("cast").arr().orEmpty().mapNotNull { it.obj()?.str("name") }.take(6)
        // Headshots at 185 px wide: sharp in a small circle even on a big 4K screen. Series list
        // each actor's roles (aggregate credits) instead of one character.
        val people = credits?.get("cast").arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { p ->
            val name = p.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val character = role(p.str("character")) ?: role(p["roles"].arr()?.firstOrNull()?.obj()?.str("character"))
            CastMember(name, character, p.str("profile_path")?.let { "$IMG/w185$it" })
        }.distinctBy { it.name }.take(MAX_PEOPLE)
        val directors = if (kind == "movie") {
            credits?.get("crew").arr().orEmpty().mapNotNull { it.obj() }.filter { it.str("job") == "Director" }.mapNotNull { it.str("name") }
        } else {
            d["created_by"].arr().orEmpty().mapNotNull { it.obj()?.str("name") }
        }
        val runtimeMin = if (kind == "movie") d.int("runtime") else d["episode_run_time"].arr()?.firstOrNull()?.toString()?.toIntOrNull()
        return VodDetails(
            plot = d.str("overview"),
            backdrop = d.str("backdrop_path")?.let { "$IMG/original$it" },
            poster = d.str("poster_path")?.let { "$IMG/w780$it" },
            genre = d["genres"].arr().orEmpty().mapNotNull { it.obj()?.str("name") }.takeIf { it.isNotEmpty() }?.joinToString(", "),
            cast = cast.takeIf { it.isNotEmpty() }?.joinToString(", "),
            director = directors.takeIf { it.isNotEmpty() }?.joinToString(", "),
            year = d.str(dateKey)?.take(4),
            // A score from a handful of votes (a new release at 10.0) says nothing; TMDB hides those too.
            rating = d.str("vote_average")?.toDoubleOrNull()?.takeIf { it > 0 && (d.int("vote_count") ?: 0) >= MIN_VOTES }
                ?.let { "%.1f".format(java.util.Locale.US, it) },
            durationSec = runtimeMin?.takeIf { it > 0 }?.times(60),
            source = "TMDB",
            people = people,
        )
    }

    /** TVmaze's singlesearch always returns its best guess; reject ones that clearly aren't this show. */
    fun tvmazeShow(json: JsonElement?, title: String, year: String?): VodDetails? {
        val show = json.obj() ?: return null
        val premiered = show.str("premiered")?.take(4)
        if (!MetaTitle.sameTitle(show.str("name").orEmpty(), title)) return null
        if (year != null && premiered != null && kotlin.math.abs(year.toInt() - premiered.toInt()) > 1) return null
        val castEntries = show["_embedded"].obj()?.get("cast").arr().orEmpty().mapNotNull { it.obj() }
        val cast = castEntries.mapNotNull { it["person"].obj()?.str("name") }.take(6)
        val people = castEntries.mapNotNull { e ->
            val person = e["person"].obj() ?: return@mapNotNull null
            val name = person.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val photo = person["image"].obj()?.let { it.str("medium") ?: it.str("original") }
            CastMember(name, role(e["character"].obj()?.str("name")), photo?.replace("http://", "https://"))
        }.distinctBy { it.name }.take(MAX_PEOPLE)
        return VodDetails(
            plot = show.str("summary")?.replace(Regex("<[^>]+>"), "")?.trim(),
            poster = show["image"].obj()?.str("original"),
            genre = show["genres"].arr().orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.takeIf { it.isNotEmpty() }?.joinToString(", "),
            cast = cast.takeIf { it.isNotEmpty() }?.joinToString(", "),
            year = premiered,
            rating = show["rating"].obj()?.str("average")?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "%.1f".format(java.util.Locale.US, it) },
            durationSec = (show.int("averageRuntime") ?: show.int("runtime"))?.takeIf { it > 0 }?.times(60),
            source = "TVmaze",
            people = people,
        )
    }
}

/** Provider info first; anything missing (or a missing rating) comes from [online]. */
fun VodDetails?.withOnline(online: VodDetails?): VodDetails? {
    if (online == null) return this
    val base = this ?: return online
    fun String?.orFrom(o: String?) = this?.takeIf { it.isNotBlank() } ?: o
    val rating = base.rating?.toDoubleOrNull()?.takeIf { it > 0 }?.let { base.rating }
    return base.copy(
        plot = base.plot.orFrom(online.plot),
        backdrop = base.backdrop.orFrom(online.backdrop),
        poster = base.poster.orFrom(online.poster),
        genre = base.genre.orFrom(online.genre),
        cast = base.cast.orFrom(online.cast),
        director = base.director.orFrom(online.director),
        year = base.year.orFrom(online.year),
        rating = rating ?: online.rating,
        durationSec = base.durationSec?.takeIf { it > 0 } ?: online.durationSec,
        source = if (rating == null && online.rating != null) online.source else base.source,
        people = base.people.ifEmpty { online.people },
    )
}

/**
 * Worth asking the internet when the provider left something out. Providers never have cast
 * photos, so a details page always asks (once per title per session; the answer is cached).
 */
fun VodDetails?.needsOnline(): Boolean =
    this == null || plot.isNullOrBlank() || cast.isNullOrBlank() || backdrop.isNullOrBlank() || people.isEmpty() ||
        rating?.toDoubleOrNull()?.takeIf { it > 0 } == null
