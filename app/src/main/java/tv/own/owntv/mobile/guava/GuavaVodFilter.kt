package tv.own.owntv.mobile.guava

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.useReaderConnection
import java.text.Normalizer
import java.util.Locale
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Guavaplayer's Library filter (mockup 16): languages and genres to tick instead of one provider category.
 *
 * Both come from the provider's category names ("FR - ENFANTS", "EN | KIDS", "4K-FR - ACTION"): the
 * leading code is the language, the rest the genre. Genres are merged across languages through a small
 * FR/EN table (Enfants = Kids, Science-fiction = Sci-Fi…); a name the table does not know stays its own
 * genre, under its own name.
 */
object GuavaVodFilter {

    /** One provider category, read: its language code (null when it has none) and its genre ([genreLabel]: the
     *  provider's own words, only for a genre the table does not know). */
    data class Parsed(val langs: Set<String>, val genreKey: String, val genreLabel: String) {
        /** The first language, for display. */
        val lang: String? get() = langs.firstOrNull { it != GuavaVodFilter.MULTI }

        /** Whether this category shows with the ticked [ticked] languages (none ticked = all). */
        fun matches(ticked: Set<String>): Boolean = ticked.isEmpty() || GuavaVodFilter.MULTI in langs || langs.any { it in ticked }
    }

    /** A category in several languages ("MULTI"): it goes with whatever language is ticked. */
    const val MULTI = "MULTI"

    /** A language of the strip: its code and how many titles its categories hold. */
    data class LangOption(val code: String, val count: Int)

    /** A genre of the sheet, merged over the ticked languages. */
    data class GenreOption(val key: String, val label: String, val langs: List<String>, val count: Int, val on: Boolean)

    private val prefix = Regex("""^\s*(?:(?:4K|UHD|FHD|HD|SD|VIP)\s*[-|:]?\s*)?([A-Z]{2,3})\s*[-|:]\s*(.+)$""")
    private val notLanguages = setOf("HD", "UHD", "FHD", "SD", "VIP", "TOP", "NEW", "ALL", "VOD", "TV", "MIX", "THE", "BOX", "HDR", "DV")

    /** Several codes the providers use for one language, shown under one chip. */
    private val langAliases = mapOf("ENG" to "EN", "UK" to "EN", "GB" to "EN", "FRA" to "FR", "VF" to "FR", "VFF" to "FR", "VOSTFR" to "FR", "ESP" to "ES", "SP" to "ES", "GER" to "DE", "ITA" to "IT", "ARA" to "AR")

    /**
     * Genre synonyms → genre key. Words are normalised (lower case, no accents, no spaces). The names shown
     * for the keys are string resources (guava_genre_<key>), so they can be translated.
     */
    private val genres: Map<String, String> = buildMap {
        fun g(key: String, vararg words: String) { words.forEach { put(it, key) } }
        g("kids", "topkids", "topkidssubs", "kinder", "bambini", "infantil", "infantis", "ninos", "criancas", "barn", "kinderserien", "enfants", "enfant", "kids", "kid", "children", "jeunesse", "junior", "dessinsanimes", "dessinanime", "cartoon", "cartoons")
        g("animation", "animacao", "animazione", "animacion", "zeichentrick", "animes", "animation", "animations", "anime", "animes", "manga")
        g("action", "action", "acao", "azione", "accion")
        g("adventure", "avventura", "aventura", "aventure", "aventures", "adventure", "adventures")
        g("comedy", "komodie", "commedia", "comedia", "comedie", "comedies", "comedy", "humour", "humor")
        g("drama", "dramatico", "dramma", "drame", "drames", "drama", "dramas")
        g("horror", "terror", "terrore", "horrorfilme", "horreur", "horror", "epouvante", "epouvantehorreur")
        g("thriller", "thriller", "thrillers", "suspense")
        g("scifi", "fantascienza", "cienciaficcion", "ficcaocientifica", "sciencefiction", "scifi", "sf", "sciencefi")
        g("western", "western", "westerns")
        g("documentary", "dokumentation", "dokumentarfilm", "doku", "documentario", "documental", "documentaire", "documentaires", "documentary", "documentaries", "docu", "docs")
        g("romance", "romance", "romantique", "romantic", "amour")
        g("fantasy", "fantastico", "fantastique", "fantasy")
        g("war", "guerra", "krieg", "kriegsfilme", "guerre", "war")
        g("crime", "krimi", "policier", "policiers", "crime", "polar")
        g("music", "musica", "musik", "musique", "music", "musical", "concert", "concerts")
        g("sport", "sport", "sports")
        g("football", "football", "fussball", "soccer", "calcio", "futbol", "futebol", "foot")
        g("basketball", "basketball", "basket")
        g("hockey", "hockey", "nhl")
        g("baseball", "baseball", "mlb")
        g("rugby", "rugby")
        g("americanfootball", "americanfootball", "nfl")
        g("fight", "ufc", "mma", "boxing", "boxe", "wwe", "catch", "wrestling", "kickboxing")
        g("motorsport", "f1", "formula1", "formule1", "formel1", "wrc", "moto", "motogp", "nascar", "rallye", "rally", "motorsport", "sportauto", "indycar")
        g("golf", "golf")
        g("cycling", "cyclisme", "cycling", "velo")
        g("handball", "handball")
        g("tennis", "tennis")
        g("afl", "afl", "australianfootball")
        g("classics", "classiques", "classique", "classico", "classici", "classic", "classics", "vieille", "vieux", "oldies", "retro")
        g("martial", "artmartiaux", "artsmartiaux", "martialarts", "kungfu", "combat")
        g("top", "top", "imdb", "imdbtop", "imdbtop100", "imdbtop250", "top100", "top250")
        g("saga", "saga", "sagas", "ensaga", "collection", "collections")
        g("ad", "description", "audiodescription")
        g("christmas", "weihnachten", "weihnachts", "weihnachtsfilme", "natale", "navidad", "natal", "noel", "christmas", "xmas")
        g("history", "storico", "storia", "historia", "historico", "histoire", "historique", "history", "historical")
        g("biography", "biografico", "biografia", "biografie", "biographie", "biography", "biopic")
        g("family", "familia", "familie", "famiglia", "famille", "family", "familial")
        g("mystery", "mystere", "mystery")
        g("reality", "realityshow", "realityshows", "realite", "telerealite", "reality", "realitytv")
        g("new", "ledernierajoute", "ledrenierajoutee", "dernierajoutee", "derniersajoutes", "novidades", "neuheiten", "novita", "dernierajout", "derniersajouts", "dernierajouts", "ajoutsrecents", "lastadded", "recentlyadded", "nouveautes", "nouveaute", "new", "newreleases", "latest", "recent", "recents")
        g("4k", "4k", "uhd", "4kuhd")
        g("netflix", "netflix")
        g("hbo", "hbomax", "hbo", "max")
        g("paramount", "paramount", "paramountplus", "paramountplusmtvstudios")
        g("discovery", "discovery", "discoveryplus", "discoveryplusmena")
        g("marvel", "marvel", "marvelstudios")
        g("showtime", "showtime")
        g("starwars", "starwars")
        g("asia", "asia", "asie", "asian", "asiatique")
        g("disney", "disney", "disneyplus")
        g("prime", "prime", "primevideo", "amazon", "amazonprime")
        g("apple", "apple", "appletv", "appletvplus")
        g("standup", "spectacle", "spectacles", "standup", "humoristes")
    }

    // Compiled once: building a Regex is slow on a Fire Stick, and parse runs over thousands of names.
    private val marks = Regex("\\p{M}+")
    private val notAlnum = Regex("[^a-z0-9]")
    private val loneLetter = Regex("""(?<![\p{L}\d])\p{L}(?![\p{L}\d])""")
    private val spaces = Regex("""\s+""")
    private val trailingYear = Regex("""(19|20)\d\d$""")

    private fun normalise(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "")
            .lowercase(Locale.ROOT).replace("&", "").replace("+", "plus").replace(notAlnum, "")

    /**
     * Language codes recognised anywhere in a name ("SÉRIES FR - NETFLIX", "NETFLIX [EN]", "|DE| KRIMI"),
     * when the name does not start with one. Upper case only, so ordinary words never count.
     */
    private val knownLangs = setOf(
        "FR", "EN", "US", "UK", "GB", "DE", "IT", "ES", "PT", "BR", "NL", "BE", "CH", "QC", "CA", "AR", "TR", "PL",
        "RU", "AL", "GR", "RO", "HU", "CZ", "SK", "SE", "NO", "DK", "FI", "IN", "PK", "IR", "KU", "AF", "MA", "DZ",
        "TN", "LAT", "MX", "JP", "KR", "CN", "ASIA", "AFR", "ENG", "FRA", "VF", "VFF", "VOSTFR", "ESP", "GER", "ITA",
        "ARA", "EX", "YU", "BG", "UA", "IL", "HR", "RS", "BA", "MK", "SI", "LT", "LV", "EE", "AM", "AZ", "GE",
    )
    private val token = Regex("""[A-Z]{2,6}""")

    /**
     * Country and language names written out ("FRANCE NETFLIX", "Deutsch Kids", "ITALIA AZIONE"), matched as
     * whole words without accents or case. Tried before the codes.
     */
    private val langWords = mapOf(
        "france" to "FR", "french" to "FR", "francais" to "FR", "francaise" to "FR",
        "english" to "EN", "anglais" to "EN", "england" to "EN", "usa" to "US", "america" to "US",
        "germany" to "DE", "deutsch" to "DE", "deutschland" to "DE", "allemand" to "DE", "german" to "DE",
        "italia" to "IT", "italy" to "IT", "italian" to "IT", "italien" to "IT", "italiano" to "IT",
        "espana" to "ES", "spain" to "ES", "spanish" to "ES", "espagnol" to "ES", "espanol" to "ES",
        "portugal" to "PT", "portugues" to "PT", "brasil" to "BR", "brazil" to "BR", "quebec" to "QC",
        "arabic" to "AR", "arabe" to "AR", "arab" to "AR", "turkey" to "TR", "turkiye" to "TR", "turk" to "TR",
        "netherlands" to "NL", "nederland" to "NL", "dutch" to "NL", "belgique" to "BE", "belgium" to "BE",
        "suisse" to "CH", "schweiz" to "CH", "canada" to "CA", "polska" to "PL", "poland" to "PL",
        "albania" to "AL", "shqip" to "AL", "greece" to "GR", "romania" to "RO", "russia" to "RU",
    )
    private val word = Regex("""\p{L}+""")

    /** Words that only say "this is a series / a film", dropped before reading the genre. */
    private val filler = Regex("""(?i)\b(s[ée]ries?|films?|filmes?|movies?|pel[ií]culas?|vod|tv)\b""")

    /** Decoration some providers put in names: superscripts, small capitals, modifier letters (« ⁴ᴷ ᴴᴰᴿ »). */
    private val decoration = Regex("""[\u0250-\u02FF\u1D00-\u1DBF\u2070-\u209F\u00B2\u00B3\u00B9]+""")

    /** Picture/sound quality words: not a genre. */
    private val quality = Regex("""(?i)(?<![\p{L}\d])(4k|8k|uhd|fhd|hd|sd|blu-?ray|remux|webrip|web-?dl|hdr10\+?|hdr|dv|dolby|vision|audio|atmos|hevc|h\.?26[45]|x26[45]|\d{3,4}p|3d)(?![\p{L}\d])""")

    /** "MULTI", "(MULTI", "MULTI-LANG", "MULTI AUDIO", "MULTILANGUES". */
    private val multi = Regex("""(?i)(?<!\p{L})multi(?:[-\s]?(?:lang(?:ue)?s?|audio|sub))?(?!\p{L})""")

    private const val SEPARATORS = " -|:[]()/.•·,+_"

    /** A language token at [range] of [text] stands between separators (or the ends) on both sides. */
    private fun standsAlone(text: String, range: IntRange): Boolean {
        val before = text.substring(0, range.first).trimEnd(' ')
        val after = text.substring(range.last + 1).trimStart(' ')
        return (before.isEmpty() || before.last() in "-|:[(/,•·") && (after.isEmpty() || after.first() in "-|:])/,•·")
    }

    private fun codeOf(token: String): String? =
        token.takeIf { it in knownLangs && it !in notLanguages }?.let { langAliases[it] ?: it }

    /** Each category name is read once: the lists ask again on every change of language or genre. */
    private val parsed = java.util.concurrent.ConcurrentHashMap<String, Parsed>()

    fun parse(categoryName: String): Parsed = parsed.getOrPut(categoryName) { parseNow(categoryName) }

    private fun parseNow(categoryName: String): Parsed {
        val name = Normalizer.normalize(categoryName, Normalizer.Form.NFKC).replace(decoration, " ").trim()
        val langs = linkedSetOf<String>()
        var rest = name

        // 1. A leading code ("FR - ENFANTS", "4K-FR - ACTION").
        prefix.find(name)?.let { m ->
            val code = m.groupValues[1].takeIf { it !in notLanguages }?.let { langAliases[it] ?: it }
            if (code != null) { langs += code; rest = m.groupValues[2] }
        }
        // 2. Else a country or language written out ("FRANCE ENFANTS").
        if (langs.isEmpty()) {
            word.findAll(name).firstOrNull { langWords.containsKey(normalise(it.value)) }?.let { hit ->
                langs += langWords.getValue(normalise(hit.value)); rest = name.removeRange(hit.range)
            }
        }
        // 3. Else the first known code standing alone anywhere ("SÉRIES FR - NETFLIX").
        if (langs.isEmpty()) {
            token.findAll(name).firstOrNull { t ->
                codeOf(t.value) != null &&
                    (t.range.first == 0 || !name[t.range.first - 1].isLetter()) &&
                    (t.range.last == name.lastIndex || !name[t.range.last + 1].isLetter())
            }?.let { hit -> langs += codeOf(hit.value)!!; rest = name.removeRange(hit.range) }
        }
        // 4. More languages: codes leading what is left ("PT | BR HBO MAX"), or standing between
        //    separators ("BE | FR", "FR/DE"); and MULTI.
        while (true) {
            rest = rest.trim { it in SEPARATORS }
            val lead = token.find(rest)?.takeIf { it.range.first == 0 && (it.range.last == rest.lastIndex || !rest[it.range.last + 1].isLetter()) }
            val code = lead?.let { codeOf(it.value) } ?: break
            langs += code
            rest = rest.removeRange(lead.range)
        }
        token.findAll(rest).filter { codeOf(it.value) != null && standsAlone(rest, it.range) }.toList().asReversed().forEach { t ->
            langs += codeOf(t.value)!!; rest = rest.removeRange(t.range)
        }
        if (multi.containsMatchIn(rest)) { langs += MULTI; rest = rest.replace(multi, " ") }

        // 5. What is left is the genre, without quality words, "séries / films" or a year.
        val hadQuality = quality.containsMatchIn(rest)
        rest = rest.replace(quality, " ").replace(filler, " ")
            // A lone letter is what is left of a decorated word ("ᴠɪsɪᴏɴ" keeps its plain "s").
            .replace(loneLetter, " ")
            .replace(spaces, " ").trim { it in SEPARATORS }
        if (rest.isEmpty()) return Parsed(langs, if (hadQuality) "4k" else "general", "")
        val words = normalise(rest).replace(trailingYear, "")
        val known = genreOf(words)
            // "Fantastico/fantascienza", "Bud Spencer & Terence Hill": the first part the table knows.
            ?: rest.split('/', '&', ',').asSequence().map { genreOf(normalise(it)) }.firstOrNull { it != null }
            // Years: "2022", "Filmes 2025-2026" → Nouveautés; "1940-1980" → Classiques.
            ?: yearsGenre(rest)
        return if (known != null) Parsed(langs, known, "")
        else Parsed(langs, "x:$words", rest.lowercase(Locale.FRENCH).replaceFirstChar { it.titlecase(Locale.FRENCH) })
    }

    private fun genreOf(words: String): String? {
        if (words.isEmpty()) return null
        genres[words]?.let { return it }
        // "SOCCER BASKETBALL": a sport group of the provider, named after the sport that follows.
        if (words.startsWith("soccer") && words.length > 6) genreOf(words.removePrefix("soccer"))?.let { return it }
        if ("ajout" in words) return "new"
        return genres.entries.filter { (w, _) -> w.length >= 4 && words.startsWith(w) }.maxByOrNull { it.key.length }?.value
    }

    private val yearRegex = Regex("""(?<!\d)(19|20)\d\d(?!\d)""")

    private fun yearsGenre(text: String): String? {
        val letters = text.replace(yearRegex, "").filter { it.isLetter() }
        if (letters.isNotEmpty()) return null
        val years = yearRegex.findAll(text).map { it.value.toInt() }.toList()
        if (years.isEmpty()) return null
        return if (years.max() >= java.time.Year.now().value - 4) "new" else "classics"
    }

    /** French first, then English, then by size. */
    fun orderLangs(options: List<LangOption>): List<LangOption> =
        options.sortedWith(compareBy<LangOption> { when (it.code) { "FR" -> 0; "EN" -> 1; "US" -> 2; else -> 3 } }.thenByDescending { it.count })

    /**
     * The categories the filter lets through, or null when it lets everything through (nothing to do).
     * [langs] empty = every language; [genresOff] = the genres unticked.
     */
    fun allowedCategories(
        categories: List<Pair<Long, String>>,
        langs: Set<String>,
        genresOff: Set<String>,
    ): Set<Long>? {
        if (langs.isEmpty() && genresOff.isEmpty()) return null
        return categories.filter { (_, name) ->
            val p = parse(name)
            p.matches(langs) && p.genreKey !in genresOff
        }.map { it.first }.toSet()
    }

    /** The genres of the ticked languages, with their counts, for the sheet. */
    fun genreOptions(
        categories: List<Pair<Long, String>>,
        counts: Map<Long, Int>,
        langs: Set<String>,
        genresOff: Set<String>,
    ): List<GenreOption> {
        data class Acc(var label: String, val langs: MutableSet<String> = linkedSetOf(), var count: Int = 0)
        val acc = linkedMapOf<String, Acc>()
        categories.forEach { (id, name) ->
            val p = parse(name)
            if (!p.matches(langs)) return@forEach
            val a = acc.getOrPut(p.genreKey) { Acc(p.genreLabel) }
            a.langs.addAll(p.langs)
            a.count += counts[id] ?: 0
        }
        return acc.map { (key, a) -> GenreOption(key, a.label, a.langs.toList(), a.count, key !in genresOff) }
            .sortedByDescending { it.count }
    }

    // ---- The query: one page of the allowed categories, in the order the Library is sorted by. ----

    private fun orderBy(sort: SettingsRepository.SortMode): String = when (sort) {
        SettingsRepository.SortMode.RATING -> "rating DESC, name ASC"
        SettingsRepository.SortMode.DATE_ADDED -> "addedAt DESC, sortOrder DESC, id DESC"
        SettingsRepository.SortMode.PLAYLIST -> "sourceId ASC, sortOrder ASC, name ASC"
        SettingsRepository.SortMode.ALPHA -> "nameKey ASC, name ASC"
    }

    private fun where(table: String, sourceIds: List<Long>, categoryIds: List<Long>, query: String): Pair<String, List<Any>> {
        val args = mutableListOf<Any>()
        val src = sourceIds.ifEmpty { listOf(-1L) }
        val cats = categoryIds.ifEmpty { listOf(-1L) }
        args.addAll(src); args.addAll(cats)
        var sql = "FROM $table WHERE sourceId IN (${src.joinToString(",") { "?" }}) AND categoryId IN (${cats.joinToString(",") { "?" }})"
        if (query.isNotBlank()) {
            sql += " AND nameKey LIKE '%' || ? || '%'"
            args.add(query.lowercase(Locale.ROOT))
        }
        return sql to args
    }

    private suspend fun ids(db: OwnTVDatabase, sql: String, args: List<Any>): List<Long> = db.useReaderConnection { c ->
        c.usePrepared(sql) { st ->
            args.forEachIndexed { i, a -> if (a is Long) st.bindLong(i + 1, a) else st.bindText(i + 1, a.toString()) }
            buildList { while (st.step()) add(st.getLong(0)) }
        }
    }

    suspend fun count(db: OwnTVDatabase, table: String, sourceIds: List<Long>, categoryIds: Set<Long>, query: String = ""): Int {
        val (from, args) = where(table, sourceIds, categoryIds.toList(), query)
        return ids(db, "SELECT COUNT(*) $from", args).firstOrNull()?.toInt() ?: 0
    }

    /** A page source over the allowed categories: ids by plain SQL, then the rows through the DAO. */
    class Source<T : Any>(
        private val db: OwnTVDatabase,
        private val table: String,
        private val sourceIds: List<Long>,
        private val categoryIds: Set<Long>,
        private val query: String,
        private val sort: SettingsRepository.SortMode,
        private val load: suspend (List<Long>) -> List<T>,
        private val idOf: (T) -> Long,
    ) : PagingSource<Int, T>() {
        override fun getRefreshKey(state: PagingState<Int, T>): Int? =
            state.anchorPosition?.let { (it - state.config.initialLoadSize / 2).coerceAtLeast(0) }

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> = try {
            val offset = params.key ?: 0
            val (from, args) = where(table, sourceIds, categoryIds.toList(), query)
            val pageIds = ids(db, "SELECT id $from ORDER BY ${orderBy(sort)} LIMIT ${params.loadSize} OFFSET $offset", args)
            val rows = if (pageIds.isEmpty()) emptyList() else load(pageIds).associateBy(idOf).let { byId -> pageIds.mapNotNull(byId::get) }
            LoadResult.Page(
                data = rows,
                prevKey = if (offset == 0) null else (offset - params.loadSize).coerceAtLeast(0),
                nextKey = if (pageIds.size < params.loadSize) null else offset + pageIds.size,
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    fun movies(db: OwnTVDatabase, dao: MovieDao, sourceIds: List<Long>, categoryIds: Set<Long>, query: String, sort: SettingsRepository.SortMode) =
        Source<MovieEntity>(db, "movies", sourceIds, categoryIds, query, sort, { dao.getByIds(it) }, { it.id })

    fun series(db: OwnTVDatabase, dao: SeriesDao, sourceIds: List<Long>, categoryIds: Set<Long>, query: String, sort: SettingsRepository.SortMode) =
        Source<SeriesEntity>(db, "series", sourceIds, categoryIds, query, sort, { dao.getSeriesByIds(it) }, { it.id })
}
