package io.github.nishankk18.tuneline.ui.vod

/**
 * Turns a provider's long, flat list of movie or series categories into a short one: a group per
 * language ("English" holds 4K, Trending, 2026, 2025 …), then Collections (franchises, and movie
 * categories named after a film or a star), Kids & family, Sports, Genres & more, Streaming
 * services, TV networks (series), 4K & 3D, By year, Other and Adult. It reads only the names, so
 * it suits any provider's naming ("VOD | English 2026", "EN - Action", "Netflix Series - Tamil" …).
 */
object CategoryGroups {
    enum class Kind(val title: String) {
        LANGUAGE("Languages"),
        COLLECTIONS("Collections"),
        KIDS("Kids & family"),
        SPORTS("Sports"),
        GENRES("Genres & more"),
        PLATFORMS("Streaming services"),
        NETWORKS("TV networks"),
        QUALITY("4K & 3D"),
        YEARS("By year"),
        OTHER("Other"),
        ADULT("Adult"),
    }

    data class Input(val id: String, val name: String)

    /** A provider category inside a group, with a short label ("2026", "4K", "Harry Potter"). */
    data class Entry(val id: String, val label: String)

    /** [key] stays the same across syncs ("lang:Hindi", "kind:SPORTS"); entries are in display order. */
    data class Group(val key: String, val title: String, val kind: Kind, val entries: List<Entry>)

    /** What a category's name says: where it goes, its language if any, and its short label. */
    data class Parsed(val kind: Kind, val language: String?, val label: String)

    /** With fewer categories than this, a plain list is quicker than groups. */
    const val MIN_TO_GROUP = 9

    /** Label of a language's general category ("VOD | Hindi" inside Hindi). */
    const val OTHER_LABEL = "Other"

    /** [series]: names that aren't a language or a genre are TV networks there, and films or stars for movies. */
    fun build(categories: List<Input>, series: Boolean = false): List<Group> {
        class Item(val index: Int, val input: Input, val parsed: Parsed)
        val byGroup = LinkedHashMap<String, MutableList<Item>>()
        categories.forEachIndexed { i, c ->
            val p = parse(c.name, series)
            val key = if (p.kind == Kind.LANGUAGE) "lang:${p.language}" else "kind:${p.kind.name}"
            byGroup.getOrPut(key) { mutableListOf() } += Item(i, c, p)
        }
        val groups = byGroup.map { (key, items) ->
            val kind = items.first().parsed.kind
            val ordered = when (kind) {
                // 4K, then Trending and the like, then the newest years, then the rest as the provider lists them.
                Kind.LANGUAGE -> items.sortedWith(compareBy({ rank(it.parsed.label) }, { -yearOf(it.parsed.label) }, { it.index }))
                Kind.YEARS -> items.sortedWith(compareBy({ -yearOf(it.parsed.label) }, { it.index }))
                Kind.COLLECTIONS, Kind.GENRES, Kind.PLATFORMS, Kind.NETWORKS -> items.sortedBy { it.parsed.label.lowercase() }
                else -> items
            }
            // Two categories with the same short label: show the provider's names instead.
            val dupes = ordered.groupingBy { it.parsed.label.lowercase() }.eachCount().filterValues { it > 1 }.keys
            val entries = ordered.map { Entry(it.input.id, if (it.parsed.label.lowercase() in dupes) plainName(it.input.name) else it.parsed.label) }
            Group(key, if (kind == Kind.LANGUAGE) items.first().parsed.language!! else kind.title, kind, entries)
        }
        val firstIndex = byGroup.mapValues { (_, items) -> items.minOf { it.index } }
        // Languages first, in the provider's order; then the other groups in a fixed order.
        return groups.sortedWith(compareBy({ if (it.kind == Kind.LANGUAGE) 0 else it.kind.ordinal }, { firstIndex.getValue(it.key) }))
    }

    fun parse(name: String, series: Boolean = false): Parsed {
        val segments = segments(name)
        val words = words(name)
        val text = " " + words.joinToString(" ") + " "
        fun hasWord(set: Set<String>) = words.any { it in set }
        fun hasPhrase(list: List<String>) = list.any { text.contains(" $it ") }

        val lang = language(segments, words, text)
        val years = words.filter { YEAR.matches(it) || DECADE.matches(it) }
        val meaningful = words.filter { it !in FILLER && it !in GENERIC && it !in years && it != "&" }

        val kind = when {
            hasWord(ADULT) -> Kind.ADULT
            hasWord(SPORTS) || hasPhrase(SPORTS_PHRASES) -> Kind.SPORTS
            hasWord(FRANCHISES) || hasPhrase(FRANCHISE_PHRASES) -> Kind.COLLECTIONS
            (hasWord(KIDS) || hasPhrase(KIDS_PHRASES)) && !hasPhrase(PLATFORM_PHRASES) -> Kind.KIDS
            lang != null -> Kind.LANGUAGE
            hasWord(COLLECTION_WORDS) || hasPhrase(COLLECTION_PHRASES) -> Kind.COLLECTIONS
            hasWord(PLATFORMS) || hasPhrase(PLATFORM_PHRASES) || segments.any { it.equals("max", ignoreCase = true) } -> Kind.PLATFORMS
            series && (hasWord(NETWORKS) || hasPhrase(NETWORK_PHRASES)) -> Kind.NETWORKS
            hasWord(GENRES) || hasPhrase(GENRE_PHRASES) -> Kind.GENRES
            meaningful.isNotEmpty() && meaningful.all { it in QUALITY } -> Kind.QUALITY
            meaningful.isEmpty() && years.isNotEmpty() -> Kind.YEARS
            // Whatever is left names something specific: a TV network for series; a film, a
            // franchise or a star ("Bruce Lee") for movies.
            meaningful.isNotEmpty() -> if (series) Kind.NETWORKS else Kind.COLLECTIONS
            else -> Kind.OTHER
        }

        var label = when (kind) {
            // A code counts only as a segment of its own ("EN |"), so "MX Player" keeps its "MX".
            Kind.LANGUAGE -> label(segments.filterNot { it.lowercase() in LANGUAGE_CODES }, drop = LANGUAGE_WORDS + VOD + lang!!.industries + lang.names, trailing = FILLER)
            Kind.COLLECTIONS -> label(segments, drop = VOD, trailing = COLLECTION_TRAILING)
            Kind.GENRES -> label(segments, drop = VOD, trailing = PLURAL_FILLER)
            else -> label(segments, drop = VOD, trailing = FILLER)
        }
        if (label.isBlank()) label = if (kind == Kind.LANGUAGE) OTHER_LABEL else plainName(name)
        return Parsed(kind, if (kind == Kind.LANGUAGE) lang?.name else null, label)
    }

    /** The provider's name without "VOD" parts: "VOD | Reality Shows" → "Reality Shows". */
    fun plainName(name: String): String = label(segments(name), drop = VOD, trailing = emptySet()).ifBlank { name.trim() }

    // ---- language ----

    /**
     * A language named in a segment of its own wins ("Hindi SonyLiV - Kannada" is Kannada), then
     * the first language named, then a code segment ("EN |"), then a film industry ("Bollywood").
     */
    private fun language(segments: List<String>, words: List<String>, text: String): Lang? {
        fun named(w: String) = LANGUAGES.firstOrNull { w in it.names }
        val whole = segments.reversed().firstNotNullOfOrNull { seg -> words(seg).singleOrNull()?.let(::named) }
        return whole
            ?: words.firstNotNullOfOrNull(::named)
            ?: LANGUAGES.firstOrNull { l -> l.phrases.any { text.contains(" $it ") } }
            ?: LANGUAGES.firstOrNull { l -> segments.any { it.lowercase() in l.codes } }
            ?: LANGUAGES.firstOrNull { l -> words.any { it in l.industries } }
    }

    // ---- labels ----

    /**
     * The segments' words minus [drop] anywhere and [trailing] words at either end of a segment
     * ("Netflix Series" → "Netflix", "Movies 2023" → "2023", "Bangla TV Series" → "Bangla"),
     * joined "A · B". A segment that is only such words disappears.
     */
    private fun label(segments: List<String>, drop: Set<String>, trailing: Set<String>): String {
        val wholeName = segments.joinToString(" ")
        // Fix the case only when the provider wrote the whole name in capitals.
        val shouting = wholeName.any { it.isLetter() } && wholeName.none { it.isLowerCase() }
        val kept = segments.mapNotNull { seg ->
            val parts = seg.split(' ').filter { it.isNotBlank() }
            if (parts.all { p -> words(p).let { w -> w.isNotEmpty() && w.all { it in drop || it in trailing } } }) return@mapNotNull null
            val out = parts.filter { p -> words(p).let { w -> w.isEmpty() || w.any { it !in drop } } }.toMutableList()
            while (out.size > 1 && words(out.first()).let { w -> w.isNotEmpty() && w.all { it in trailing } }) out.removeAt(0)
            var removed = false
            while (out.size > 1 && words(out.last()).let { w -> w.isNotEmpty() && w.all { it in trailing } }) {
                out.removeAt(out.lastIndex)
                removed = true
            }
            // "… TV Series" / "… Web Series": the "TV" goes with it.
            if (removed && out.isNotEmpty() && words(out.last()).singleOrNull() in setOf("tv", "web")) out.removeAt(out.lastIndex)
            out.takeIf { it.isNotEmpty() }
        }
        return kept.joinToString(" · ") { seg -> seg.joinToString(" ") { if (shouting) pretty(it) else it } }.trim()
    }

    /** "ENGLISH" → "English", but "FIFA", "4K" and "HBO" stay as they are. */
    private fun pretty(word: String): String {
        val letters = word.filter { it.isLetter() }
        // Two letters or fewer ("UK", "A&E") is a code, not a shouted word.
        if (letters.length <= 2 || word.any { it.isDigit() }) return word
        if (words(word).firstOrNull() in ACRONYMS) return word
        return word.lowercase().replaceFirstChar { it.titlecase() }
    }

    private fun rank(label: String): Int {
        val w = words(label)
        return when {
            w.any { it in QUALITY } -> 0
            w.any { it in HIGHLIGHTS } -> 1
            w.any { YEAR.matches(it) || DECADE.matches(it) } -> 2
            label == OTHER_LABEL -> 4
            else -> 3
        }
    }

    /** The newest year a label mentions ("2010-2019" → 2019, "90s" → 1999); -1 when none. */
    private fun yearOf(label: String): Int {
        val w = words(label)
        w.filter { YEAR.matches(it) }.maxOfOrNull { it.toInt() }?.let { return it }
        w.firstOrNull { DECADE.matches(it) }?.let { d ->
            val n = d.filter { it.isDigit() }.toInt()
            return (if (n >= 1900) n else if (n >= 20) 1900 + n else 2000 + n) + 9
        }
        return -1
    }

    // ---- text ----

    /** "4K VOD | English" → ["4K VOD", "English"]; "[EN] Action" → ["EN", "Action"]; "Telugu (2026)" → ["Telugu", "2026"]. */
    private fun segments(name: String): List<String> =
        name.map { if (it in "[]()|｜:»›•·/\\") '|' else it }.joinToString("")
            .split('|')
            .flatMap { it.split(" - ", " – ", " — ") }
            .map { it.trim(' ', '-', '–', '—', '*', '#', '.', ',', '_') }
            .filter { it.isNotEmpty() }

    /** Lower-case words: "Sci-Fi" → "scifi", "90's" → "90s", "2010-2019" → "2010", "2019"; "+" and "&" kept. */
    private fun words(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        fun flush() {
            if (sb.isNotEmpty()) out += sb.toString()
            sb.setLength(0)
        }
        for ((i, ch) in text.withIndex()) {
            when {
                ch.isLetterOrDigit() -> sb.append(ch.lowercaseChar())
                ch == '+' -> sb.append('+')
                ch == '&' -> { flush(); out += "&" }
                ch == '\'' || ch == '’' -> Unit
                ch == '-' && text.getOrNull(i - 1)?.isLetter() == true && text.getOrNull(i + 1)?.isLetter() == true -> Unit
                else -> flush()
            }
        }
        flush()
        return out
    }

    private val YEAR = Regex("(19[2-9][0-9]|20[0-4][0-9])")
    private val DECADE = Regex("(19)?[2-9]0s")

    // ---- vocabulary ----

    private class Lang(
        val name: String,
        val names: Set<String>,
        val codes: Set<String> = emptySet(),
        val industries: Set<String> = emptySet(),
        val phrases: Set<String> = emptySet(),
    )

    private val LANGUAGES = listOf(
        Lang("English", setOf("english"), setOf("en", "eng", "us", "usa", "uk", "gb"), setOf("hollywood")),
        Lang("Hindi", setOf("hindi"), setOf("hi", "hin"), setOf("bollywood")),
        Lang("Pakistani", setOf("pakistani", "urdu"), setOf("ur", "urd", "pk"), setOf("lollywood")),
        Lang("Telugu", setOf("telugu", "telgu"), setOf("te", "tel"), setOf("tollywood")),
        Lang("Tamil", setOf("tamil"), setOf("ta", "tam"), setOf("kollywood")),
        Lang("Malayalam", setOf("malayalam", "malyalam"), setOf("ml", "mal"), setOf("mollywood")),
        Lang("Kannada", setOf("kannada"), setOf("kn", "kan"), setOf("sandalwood")),
        Lang("Marathi", setOf("marathi"), setOf("mr")),
        Lang("Bengali", setOf("bengali", "bangla", "bangali"), setOf("bn", "ben"), setOf("dhallywood")),
        Lang("Punjabi", setOf("punjabi"), setOf("pa", "pun"), setOf("pollywood")),
        Lang("Gujarati", setOf("gujarati", "gujrati"), setOf("gu", "guj"), setOf("dhollywood")),
        Lang("Odia", setOf("odia", "oriya"), emptySet(), setOf("ollywood")),
        Lang("Bhojpuri", setOf("bhojpuri")),
        Lang("Nepali", setOf("nepali"), setOf("np")),
        Lang("Sinhala", setOf("sinhala", "sinhalese")),
        Lang("Spanish", setOf("spanish", "espanol", "español", "castellano", "latino"), setOf("es", "esp", "spa", "mx"), setOf("mexican")),
        Lang("Portuguese", setOf("portuguese", "portugues", "português", "brazilian"), setOf("pt", "br", "por")),
        Lang("French", setOf("french", "francais", "français"), setOf("fr", "fre", "fra")),
        Lang("German", setOf("german", "deutsch"), setOf("de", "ger", "deu")),
        Lang("Italian", setOf("italian", "italiano"), setOf("ita")),
        Lang("Dutch", setOf("dutch", "nederlands"), setOf("nl")),
        Lang("Polish", setOf("polish", "polski"), setOf("pl", "pol")),
        Lang("Russian", setOf("russian"), setOf("ru", "rus")),
        Lang("Turkish", setOf("turkish", "turkce", "türkçe"), setOf("tr", "tur")),
        Lang("Arabic", setOf("arabic"), setOf("ar", "ara")),
        Lang("Persian", setOf("persian", "farsi", "iranian"), setOf("ir", "fa")),
        Lang("Korean", setOf("korean", "kdrama", "kdramas"), setOf("kr", "ko", "kor")),
        Lang("Japanese", setOf("japanese"), setOf("jp", "ja", "jpn")),
        Lang("Chinese", setOf("chinese", "mandarin", "cantonese"), setOf("cn", "zh")),
        Lang("Filipino", setOf("filipino", "tagalog", "pinoy"), setOf("ph")),
        Lang("Indonesian", setOf("indonesian")),
        Lang("Thai", setOf("thai"), setOf("th")),
        Lang("Vietnamese", setOf("vietnamese"), setOf("vn")),
        Lang("Greek", setOf("greek"), setOf("gr")),
        Lang("Swedish", setOf("swedish"), setOf("se")),
        Lang("Norwegian", setOf("norwegian")),
        Lang("Danish", setOf("danish"), setOf("dk")),
        Lang("Finnish", setOf("finnish")),
        Lang("Romanian", setOf("romanian"), setOf("ro")),
        Lang("Hungarian", setOf("hungarian"), setOf("hu")),
        Lang("Czech", setOf("czech"), setOf("cz")),
        Lang("Albanian", setOf("albanian")),
        Lang("Ex-Yu", setOf("exyu", "serbian", "croatian", "bosnian")),
        Lang("Hebrew", setOf("hebrew", "israeli")),
        Lang("Kurdish", setOf("kurdish")),
        Lang("Afrikaans", setOf("afrikaans")),
        Lang(
            "Multi-language", setOf("multiaudio", "multilanguage", "multilingual", "dualaudio"),
            phrases = setOf("multi audio", "dual audio", "multi language"),
        ),
    )

    /** Every language's names: dropped from labels inside a language ("Hindi SonyLiV - Kannada" → "SonyLiV"). */
    private val LANGUAGE_WORDS: Set<String> = LANGUAGES.flatMap { it.names }.toSet() + setOf("multi", "dual", "audio", "language")
    private val LANGUAGE_CODES: Set<String> = LANGUAGES.flatMap { it.codes }.toSet()

    private val VOD = setOf("vod")

    /** Words that only say "these are movies/series"; dropped from the end of labels. */
    private val FILLER = setOf("vod", "movies", "movie", "films", "film", "series", "shows")
    private val PLURAL_FILLER = setOf("vod", "movies", "films", "series", "shows")

    /** Too vague to be a film's or a network's name. */
    private val GENERIC = setOf(
        "other", "others", "misc", "miscellaneous", "general", "mix", "mixed", "various", "random", "test", "backup",
        "request", "requests", "requested", "update", "updates", "added", "recent", "recently", "unknown", "uncategorized",
        "uncategorised", "default", "all", "new", "latest", "more", "extra", "extras", "premium", "vip", "hd", "fhd", "sd",
        "tv", "web", "full", "the", "of", "and", "in", "on", "a", "multi", "audio", "dual", "dubbed", "dub", "subbed", "sub",
    )

    /** Shown right after 4K inside a language. */
    private val HIGHLIGHTS = setOf("trending", "popular", "top", "featured", "hot", "new", "latest", "recent", "recently")

    private val QUALITY = setOf("4k", "uhd", "2160p", "3d", "hdr", "hdr10", "imax", "dolbyvision")

    private val ADULT = setOf("adult", "adults", "xxx", "18+", "porn", "erotic", "erotica", "nsfw")

    private val SPORTS = setOf(
        "sport", "sports", "fifa", "football", "soccer", "cricket", "ipl", "wwe", "aew", "ufc", "mma", "boxing", "f1",
        "formula1", "nba", "nfl", "nhl", "mlb", "olympic", "olympics", "tennis", "wimbledon", "golf", "racing", "motogp",
        "nascar", "wrestling", "ppv", "rugby", "kabaddi", "darts", "snooker", "cycling", "athletics", "bundesliga",
        "laliga", "uefa", "superbowl", "t20", "replays", "espn", "bein", "dazn", "skysports",
    )
    private val SPORTS_PHRASES = listOf(
        "world cup", "premier league", "champions league", "la liga", "serie a", "super bowl", "formula 1",
        "formula one", "grand prix", "test match", "copa america", "full match", "match replay", "sky sports", "tnt sports",
    )

    private val KIDS = setOf(
        "kids", "kid", "children", "childrens", "child", "cartoon", "cartoons", "animation", "animated",
        "toddler", "toddlers", "preschool", "disney", "pixar", "dreamworks", "nickelodeon", "cocomelon", "cbeebies",
        "cbbc", "boomerang", "pogo", "cartoonito", "babytv", "nickjr",
    )
    private val KIDS_PHRASES = listOf("nick jr", "disney junior", "disney jr", "baby tv")

    /** Franchises: a collection even if the name also has a genre or a language in it. */
    private val FRANCHISES = setOf(
        "marvel", "mcu", "dceu", "007", "avengers", "xmen", "transformers", "jurassic", "terminator", "rambo", "bourne",
        "twilight", "hobbit", "godzilla", "monsterverse", "conjuring", "spiderman", "batman", "superman", "shrek",
        "minions", "madagascar", "baahubali", "bahubali", "kgf", "pushpa", "krrish", "golmaal", "housefull", "dhoom",
        "singham", "dabangg",
    )
    private val FRANCHISE_PHRASES = listOf(
        "star wars", "star trek", "harry potter", "james bond", "fast & furious", "fast and furious",
        "lord of the rings", "middle earth", "wizarding world", "mission impossible", "john wick", "die hard",
        "indiana jones", "pirates of the caribbean", "hunger games", "back to the future", "the godfather",
        "planet of the apes", "toy story", "kung fu panda", "ice age", "how to train your dragon", "men in black",
        "final destination", "resident evil", "the purge", "despicable me", "hotel transylvania", "hera pheri",
        "munna bhai", "dc comics", "dc universe", "american pie", "scary movie",
    )

    private val COLLECTION_WORDS = setOf(
        "collection", "collections", "saga", "sagas", "trilogy", "trilogies", "franchise", "franchises", "boxset",
        "boxsets", "anthology", "quadrilogy",
    )
    private val COLLECTION_PHRASES = listOf("box set", "all parts")

    /** Dropped from the end of a collection's label: "Harry Potter Collection" → "Harry Potter" (but "Scary Movie" stays). */
    private val COLLECTION_TRAILING = COLLECTION_WORDS + setOf("vod", "box", "set", "all", "parts", "complete", "series", "movies", "films")

    private val PLATFORMS = setOf(
        "netflix", "amazon", "prime", "primevideo", "hotstar", "jiohotstar", "jiocinema", "hbo", "hbomax", "hulu",
        "appletv", "appletv+", "paramount", "paramount+", "peacock", "zee5", "sonyliv", "voot", "mxplayer", "aha",
        "hoichoi", "altbalaji", "erosnow", "sunnxt", "starz", "showtime", "crunchyroll", "mubi", "shemaroo", "hungama",
        "chaupal", "disney+", "disneyplus", "disneyplus+", "discovery+", "youtube", "britbox", "stan", "shudder", "acorn",
        "epix", "mgm", "iplayer", "itvx",
    )
    private val PLATFORM_PHRASES = listOf(
        "prime video", "disney+", "disney plus", "apple tv", "apple tv+", "hbo max", "sony liv", "jio cinema",
        "jio hotstar", "mx player", "eros now", "sun nxt", "alt balaji", "lionsgate play", "zee 5", "voot select",
        "itv hub", "etv win",
    )

    /** TV networks and channels (series only). */
    private val NETWORKS = setOf(
        "abc", "nbc", "cbs", "fox", "amc", "bbc", "itv", "tlc", "tnt", "mtv", "vh1", "bet", "bravo", "pbs", "cw", "e4",
        "syfy", "freeform", "discovery", "cinemax", "channel4", "trutv", "sky", "network", "networks", "channel",
    )
    private val NETWORK_PHRASES = listOf(
        "abc family", "a & e", "national geo", "nat geo", "national geographic", "animal planet", "usa network", "channel 4",
    )

    private val GENRES = setOf(
        "action", "adventure", "anime", "biography", "biographies", "biopic", "biopics", "comedy", "comedies", "crime",
        "documentary", "documentaries", "docuseries", "docu", "drama", "dramas", "fantasy", "history", "historical",
        "horror", "music", "musical", "musicals", "mystery", "romance", "romantic", "romcom", "scifi", "thriller",
        "thrillers", "suspense", "war", "western", "westerns", "standup", "concert", "concerts", "christmas", "xmas",
        "holiday", "holidays", "halloween", "religious", "devotional", "spiritual", "mythology", "mythological", "lgbt",
        "lgbtq", "shorts", "classic", "classics", "oscar", "oscars", "award", "awards", "imdb", "trending", "popular",
        "blockbuster", "blockbusters", "superhero", "superheroes", "zombie", "zombies", "survival", "disaster", "spy",
        "heist", "psychological", "noir", "epic", "martial", "kungfu", "regional", "international", "foreign", "indie",
        "independent", "festival", "cult", "cam", "hdcam", "telesync", "theatre", "theater", "cinema", "family",
        "nature", "wildlife", "travel", "food", "fitness", "education", "educational", "science", "space", "reality",
        "soap", "soaps", "quran", "islamic", "bible", "gospel", "bhajan", "bhajans", "kirtan", "gurbani", "asian",
        "african", "southafrica",
    )
    private val GENRE_PHRASES = listOf(
        "true crime", "short films", "short film", "stand up", "science fiction", "top rated", "top 250", "new releases",
        "new release", "box office", "must watch", "best of", "south indian", "world cinema", "old is gold",
        "theatre print", "cam rip", "award winning", "award winners", "tv movie", "tv movies", "daily soap", "south africa",
    )

    /** Kept upper-case when a name written all in capitals is tidied up. */
    private val ACRONYMS = setOf(
        "fifa", "wwe", "aew", "ufc", "mma", "ipl", "nba", "nfl", "nhl", "mlb", "uefa", "hbo", "dc", "mcu", "dceu", "imdb",
        "uhd", "hdr", "hd", "fhd", "sd", "tv", "usa", "uk", "us", "bbc", "ppv", "cam", "ts", "lgbt", "lgbtq", "mx", "kgf",
        "rrr", "xxx", "abc", "nbc", "cbs", "amc", "fx", "itv", "rtl", "vip", "tlc", "tnt", "mtv", "vh1", "bet", "pbs",
        "cw", "etv", "espn", "mgm", "cbc", "zee5",
    )
}
