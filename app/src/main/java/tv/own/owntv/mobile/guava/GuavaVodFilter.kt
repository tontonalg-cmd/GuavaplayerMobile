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
    data class Parsed(val lang: String?, val genreKey: String, val genreLabel: String)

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
        g("kids", "enfants", "enfant", "kids", "kid", "children", "jeunesse", "junior", "dessinsanimes", "dessinanime", "cartoon", "cartoons")
        g("animation", "animation", "animations", "anime", "animes", "manga")
        g("action", "action")
        g("adventure", "aventure", "aventures", "adventure", "adventures")
        g("comedy", "comedie", "comedies", "comedy", "humour", "humor")
        g("drama", "drame", "drames", "drama", "dramas")
        g("horror", "horreur", "horror", "epouvante", "epouvantehorreur")
        g("thriller", "thriller", "thrillers", "suspense")
        g("scifi", "sciencefiction", "scifi", "sf", "sciencefi")
        g("western", "western", "westerns")
        g("documentary", "documentaire", "documentaires", "documentary", "documentaries", "docu", "docs")
        g("romance", "romance", "romantique", "romantic", "amour")
        g("fantasy", "fantastique", "fantasy")
        g("war", "guerre", "war")
        g("crime", "policier", "policiers", "crime", "polar")
        g("music", "musique", "music", "musical", "concert", "concerts")
        g("sport", "sport", "sports")
        g("christmas", "noel", "christmas", "xmas")
        g("history", "histoire", "historique", "history", "historical")
        g("biography", "biographie", "biography", "biopic")
        g("family", "famille", "family", "familial")
        g("mystery", "mystere", "mystery")
        g("reality", "realityshow", "realityshows", "realite", "telerealite", "reality", "realitytv")
        g("new", "dernierajout", "derniersajouts", "dernierajouts", "ajoutsrecents", "lastadded", "recentlyadded", "nouveautes", "nouveaute", "new", "newreleases", "latest", "recent", "recents")
        g("4k", "4k", "uhd", "4kuhd")
        g("netflix", "netflix")
        g("disney", "disney", "disneyplus")
        g("prime", "prime", "primevideo", "amazon", "amazonprime")
        g("apple", "apple", "appletv", "appletvplus")
        g("standup", "spectacle", "spectacles", "standup", "humoristes")
    }

    private fun normalise(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT).replace("&", "").replace("+", "plus").replace(Regex("[^a-z0-9]"), "")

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
    private val filler = Regex("""(?i)\b(s[ée]ries?|films?|movies?|vod|tv)\b""")

    fun parse(categoryName: String): Parsed {
        val name = categoryName.trim()
        val m = prefix.find(name)
        var code = m?.groupValues?.get(1)?.takeIf { it !in notLanguages }?.let { langAliases[it] ?: it }
        var rest = if (code != null) m!!.groupValues[2] else name
        if (code == null) {
            // A country or language written out ("FRANCE ENFANTS").
            val hit = word.findAll(name).firstOrNull { langWords.containsKey(normalise(it.value)) }
            if (hit != null) {
                code = langWords.getValue(normalise(hit.value))
                rest = name.removeRange(hit.range)
            }
        }
        if (code == null) {
            // No leading code: the first known code standing alone anywhere in the name.
            val hit = token.findAll(name).firstOrNull { t ->
                t.value in knownLangs &&
                    (t.range.first == 0 || !name[t.range.first - 1].isLetter()) &&
                    (t.range.last == name.lastIndex || !name[t.range.last + 1].isLetter())
            }
            if (hit != null) {
                code = langAliases[hit.value] ?: hit.value
                rest = name.removeRange(hit.range)
            }
        }
        rest = rest.replace(filler, " ").trim(' ', '-', '|', ':', '[', ']', '(', ')', '/', '.', '•', '·').trim()
        // Nothing left once the language is gone ("FRANCE SÉRIES"): the language's general category.
        if (rest.isEmpty()) return Parsed(code, "general", "")
        val words = normalise(rest).replace(Regex("""(19|20)\d\d$"""), "")
        val known = genres[words]
            ?: genres.entries.firstOrNull { (w, _) -> w.length >= 4 && words.startsWith(w) }?.value
        return if (known != null) Parsed(code, known, "")
        else Parsed(code, "x:$words", rest.lowercase(Locale.FRENCH).replaceFirstChar { it.titlecase(Locale.FRENCH) })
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
            (langs.isEmpty() || p.lang in langs) && p.genreKey !in genresOff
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
            if (langs.isNotEmpty() && p.lang !in langs) return@forEach
            val a = acc.getOrPut(p.genreKey) { Acc(p.genreLabel) }
            p.lang?.let(a.langs::add)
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
