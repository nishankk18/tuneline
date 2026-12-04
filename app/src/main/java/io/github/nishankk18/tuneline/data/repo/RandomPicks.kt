package io.github.nishankk18.tuneline.data.repo

import io.github.nishankk18.tuneline.data.db.ProgressEntity
import io.github.nishankk18.tuneline.data.db.AppDatabase
import io.github.nishankk18.tuneline.data.db.CatalogTitle
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.data.meta.DiscoverItem
import io.github.nishankk18.tuneline.data.meta.MetaTitle
import io.github.nishankk18.tuneline.data.meta.MetadataService
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class Language(val code: String, val name: String)

/** Languages offered on the Random screen (ISO 639-1, as TMDB uses). */
val RANDOM_LANGUAGES = listOf(
    Language("en", "English"), Language("hi", "Hindi"), Language("te", "Telugu"), Language("ta", "Tamil"),
    Language("ml", "Malayalam"), Language("kn", "Kannada"), Language("mr", "Marathi"), Language("bn", "Bengali"),
    Language("pa", "Punjabi"), Language("ko", "Korean"), Language("ja", "Japanese"), Language("es", "Spanish"),
    Language("fr", "French"),
)

/** A genre with its TMDB ids; series have fewer genres, so some are movie-only. */
data class Genre(val label: String, val movieId: Int?, val tvId: Int?, val any: Boolean = false) {
    fun id(series: Boolean) = if (series) tvId else movieId
    fun availableFor(series: Boolean) = any || id(series) != null
}

val RANDOM_GENRES = listOf(
    Genre("Any", null, null, any = true),
    Genre("Action", 28, 10759), Genre("Comedy", 35, 35), Genre("Drama", 18, 18),
    Genre("Thriller", 53, 9648), Genre("Romance", 10749, null), Genre("Horror", 27, null),
    Genre("Crime", 80, 80), Genre("Sci-Fi", 878, 10765), Genre("Adventure", 12, 10759),
    Genre("Family", 10751, 10751), Genre("Animation", 16, 16), Genre("Mystery", 9648, 9648),
    Genre("Fantasy", 14, 10765), Genre("Documentary", 99, 99), Genre("Reality", null, 10764),
)

/**
 * "Random": five titles in the chosen languages and genre that are actually in the provider's
 * catalog. Provider lists carry no language or genre, so TMDB's popular titles are matched against
 * the catalog by title and year; Shuffle keeps drawing new TMDB pages without repeats.
 */
class RandomPicks(private val db: AppDatabase, private val meta: MetadataService) {

    data class Pick(
        val key: String,
        val title: String,
        val poster: String?,
        val year: String?,
        val rating: String?,
        val language: String,
        val vod: VodEntity? = null,
        val series: SeriesEntity? = null,
    )

    data class Result(val picks: List<Pick>, val note: String? = null)

    private class Index(val stamp: String, val map: Map<String, List<CatalogTitle>>)

    /** Per query: what's been found and shown, so Shuffle moves on to new titles. */
    private class Session(val query: String) {
        val pool = LinkedHashMap<String, Pick>()
        val shown = HashSet<String>()
        val triedPages = HashMap<String, MutableSet<Int>>()
        val totalPages = HashMap<String, Int>()
    }

    private val mutex = Mutex()
    private val indexes = HashMap<Boolean, Index>()
    private var session: Session? = null

    /** [skipWatched]: leave out titles marked Watched or Continue (any started episode, for a series). */
    suspend fun next(
        playlist: PlaylistEntity,
        series: Boolean,
        languages: List<String>,
        genre: Genre,
        count: Int = 5,
        skipWatched: Boolean = false,
    ): Result = mutex.withLock {
        if (languages.isEmpty()) return Result(emptyList(), "Pick at least one language")
        // Read now, not once per session: something watched since the last Shuffle drops out too.
        val seen = if (skipWatched) seen(playlist, series) else emptySet()
        if (!meta.hasTmdbKey()) return fallback(playlist, series, languages, count, seen)

        val query = "${playlist.id}|$series|${languages.sorted()}|${genre.label}"
        val s = session?.takeIf { it.query == query } ?: Session(query).also { session = it }
        val index = index(playlist, series)
        val kind = if (series) "tv" else "movie"

        var fetches = 0
        // Every chosen language gets searched before stopping, or the first one to answer (usually
        // English, with the most titles in a catalog) fills all five slots.
        fun unsearched() = languages.filter { s.triedPages[it].isNullOrEmpty() && untriedPages(s, it).isNotEmpty() }
        // Watched titles stay in the pool (they count again if the option is turned off) but never fill a slot.
        fun available() = s.pool.keys.count { it !in s.shown && it !in seen }
        while ((available() < count || unsearched().isNotEmpty()) && fetches < MAX_FETCHES) {
            // Each fetch is one random, not-yet-seen page of popular titles in one of the languages,
            // languages not searched yet first.
            val lang = unsearched().randomOrNull() ?: languages.filter { untriedPages(s, it).isNotEmpty() }.randomOrNull() ?: break
            val page = untriedPages(s, lang).random()
            s.triedPages.getOrPut(lang) { mutableSetOf() } += page
            fetches++
            val found = meta.discover(kind, lang, genre.id(series), page) ?: continue
            s.totalPages[lang] = found.totalPages
            for (item in found.items) {
                val hit = RandomMatcher.match(item, index) ?: continue
                val key = (if (series) "s:" else "m:") + hit.id
                if (key in s.pool) continue
                s.pool[key] = load(playlist, series, hit, item, key) ?: continue
            }
        }

        val unwatched = s.pool.values.filter { it.key !in seen }
        var fresh = unwatched.filter { it.key !in s.shown }
        var note: String? = null
        if (fresh.isEmpty() && unwatched.isNotEmpty()) {
            // Everything found has been shown: start the round again rather than show nothing.
            s.shown.clear()
            fresh = unwatched
            note = "That's everything found for this choice, starting over"
        }
        val picks = RandomMatcher.mixLanguages(fresh.shuffled(), count)
        s.shown += picks.map { it.key }
        Log.i("Random", "${genre.label}/${if (series) "tv" else "movie"} ${languages.joinToString(",")}: $fetches pages, " +
            "${s.pool.size} in catalog, showing ${picks.joinToString { it.language.ifBlank { "?" } }}")
        Result(
            picks,
            note ?: when {
                picks.isNotEmpty() -> null
                s.pool.isNotEmpty() -> "You've watched everything found for this choice. Try another genre, or turn off Skip watched."
                else -> "Nothing in your catalog matches. Try another genre or add a language."
            },
        )
    }

    /** Keys ("m:id", "s:id") of titles marked Watched or Continue in this playlist. */
    private suspend fun seen(playlist: PlaylistEntity, series: Boolean): Set<String> =
        RandomMatcher.seenKeys(db.user().progressList(playlist.id, if (series) ContentType.SERIES else ContentType.VOD), series)

    private fun untriedPages(s: Session, lang: String): List<Int> {
        // Until TMDB tells us how many pages exist, assume a few; never go deeper than the popular top.
        val cap = minOf(s.totalPages[lang] ?: 5, MAX_PAGE)
        val tried = s.triedPages[lang].orEmpty()
        return (1..cap).filter { it !in tried }
    }

    private suspend fun load(playlist: PlaylistEntity, series: Boolean, hit: CatalogTitle, item: DiscoverItem, key: String): Pick? {
        val lang = RANDOM_LANGUAGES.firstOrNull { it.code == item.language }?.name ?: item.language.uppercase()
        return if (series) {
            val e = db.series().get(playlist.id, hit.id) ?: return null
            Pick(key, e.name, e.poster, item.year ?: e.year, item.rating ?: e.rating, lang, series = e)
        } else {
            val e = db.vod().get(playlist.id, hit.id) ?: return null
            Pick(key, e.name, e.poster, item.year ?: e.year, item.rating ?: e.rating, lang, vod = e)
        }
    }

    /** Title → catalog rows, built once per catalog sync (tens of thousands of titles). */
    private suspend fun index(playlist: PlaylistEntity, series: Boolean): Map<String, List<CatalogTitle>> {
        val stamp = "${playlist.id}|${playlist.lastCatalogSync}"
        indexes[series]?.takeIf { it.stamp == stamp }?.let { return it.map }
        val rows = if (series) db.series().titles(playlist.id) else db.vod().titles(playlist.id)
        val map = withContext(Dispatchers.Default) { RandomMatcher.buildIndex(rows) }
        indexes[series] = Index(stamp, map)
        return map
    }

    /** Without a TMDB key: random titles from categories named after the languages (no genre). */
    private suspend fun fallback(playlist: PlaylistEntity, series: Boolean, languages: List<String>, count: Int, seen: Set<String>): Result {
        val names = RANDOM_LANGUAGES.filter { it.code in languages }.map { it.name }
        val type = if (series) ContentType.SERIES else ContentType.VOD
        val cats = db.categories().observe(playlist.id, type).first()
            .filter { c -> names.any { c.category.name.contains(it, ignoreCase = true) } }
            .map { it.category.id }
        val note = "Genres need a free TMDB key (Settings → Movie info). For now these are random titles from your language categories."
        if (cats.isEmpty()) return Result(emptyList(), note)
        // Draw extra so leaving out watched titles still fills the row.
        val draw = if (seen.isEmpty()) count else count * 4
        val picks = if (series) {
            db.series().randomIn(playlist.id, cats, draw).map { Pick("s:${it.id}", it.name, it.poster, it.year, it.rating, "", series = it) }
        } else {
            db.vod().randomIn(playlist.id, cats, draw).map { Pick("m:${it.id}", it.name, it.poster, it.year, it.rating, "", vod = it) }
        }.filter { it.key !in seen }.take(count)
        return Result(picks, note)
    }

    private companion object {
        const val MAX_FETCHES = 9
        const val MAX_PAGE = 25
    }
}

/** Pure matching helpers (unit-tested). */
object RandomMatcher {
    fun buildIndex(rows: List<CatalogTitle>): Map<String, List<CatalogTitle>> {
        val map = HashMap<String, MutableList<CatalogTitle>>(rows.size)
        for (r in rows) {
            val parsed = MetaTitle.parse(r.name)
            val key = MetaTitle.key(parsed.title)
            if (key.isEmpty()) continue
            map.getOrPut(key) { ArrayList(1) } += r.copy(year = parsed.year ?: r.year)
        }
        return map
    }

    /** The catalog row for a TMDB title: same title (or original title) and a year within one. */
    fun match(item: DiscoverItem, index: Map<String, List<CatalogTitle>>): CatalogTitle? {
        val year = item.year?.toIntOrNull()
        for (title in listOfNotNull(item.title, item.originalTitle).distinct()) {
            val rows = index[MetaTitle.key(title)] ?: continue
            rows.firstOrNull { r ->
                val y = r.year?.take(4)?.toIntOrNull()
                year == null || y == null || abs(year - y) <= 1
            }?.let { return it }
        }
        return null
    }

    /** Takes [count] picks round-robin across languages so one language doesn't fill the row. */
    fun <T : Any> mixLanguages(items: List<T>, count: Int, language: (T) -> String): List<T> {
        val queues = items.groupBy(language).values.map { ArrayDeque(it) }.shuffled()
        val out = ArrayList<T>(count)
        while (out.size < count && queues.any { it.isNotEmpty() }) {
            for (q in queues) {
                if (out.size == count) break
                q.removeFirstOrNull()?.let(out::add)
            }
        }
        return out
    }

    fun mixLanguages(items: List<RandomPicks.Pick>, count: Int) = mixLanguages(items, count) { it.language }

    /**
     * Pick keys of titles you've watched or started: a movie marked Watched or Continue, or a
     * series with any such episode (episode progress is keyed "seriesId/episodeId").
     */
    fun seenKeys(progress: List<ProgressEntity>, series: Boolean): Set<String> =
        progress.filter { it.watchState() != WatchState.NONE }
            .mapTo(HashSet()) { if (series) "s:" + it.itemKey.substringBefore('/') else "m:" + it.itemKey }
}
