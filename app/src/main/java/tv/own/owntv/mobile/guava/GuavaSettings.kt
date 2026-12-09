package tv.own.owntv.mobile.guava

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Guavaplayer's own settings on the phone, kept apart from OwnTV's: the simple mode (per profile), as on
 * the TV. Initialised from the Application before any screen reads it.
 */
object GuavaSettings {
    private const val PREFS = "guavaplayer"
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private fun simpleKey(profileId: Long) = "simple_mode_$profileId"

    fun isSimpleMode(profileId: Long): Boolean = prefs?.getBoolean(simpleKey(profileId), false) ?: false

    fun setSimpleMode(profileId: Long, on: Boolean) {
        prefs?.edit()?.putBoolean(simpleKey(profileId), on)?.apply()
    }

    /** The simple mode of [profileId], updated as it changes. */
    fun simpleMode(profileId: Long): Flow<Boolean> = callbackFlow {
        val p = prefs
        trySend(isSimpleMode(profileId))
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == simpleKey(profileId)) trySend(isSimpleMode(profileId))
        }
        p?.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { p?.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    private const val DEFAULTS_M1_KEY = "defaults_m1"
    private const val DEFAULTS_M2_KEY = "defaults_m2"
    private const val DEFAULTS_M3_KEY = "defaults_m3"

    /**
     * Third batch, once per install (asked 9/12/2026, same as the TV's v8): Films and Séries open on all
     * titles at each start, not on the last category picked — a newcomer left on « Historique » saw only
     * a few films. Still switchable in the settings.
     */
    suspend fun applyDefaultsM3Once(settings: tv.own.owntv.core.settings.SettingsRepository) {
        val p = prefs ?: return
        if (p.getBoolean(DEFAULTS_M3_KEY, false)) return
        settings.setRememberCategoryMovies(false)
        settings.setRememberCategorySeries(false)
        p.edit().putBoolean(DEFAULTS_M3_KEY, true).apply()
    }

    /** Guavaplayer's own TMDB relay (a Cloudflare Worker holding the TMDB key); the path segment is its token. */
    const val GUAVA_METADATA_SERVER = "https://guava-tmdb.tontonalg.workers.dev/HyssIdisfbAz6XAn"

    /**
     * Once per install: film and series details and the trending row come through Guavaplayer's own relay,
     * since OwnTV's shared server does not answer forks. Only when no personal TMDB key and no server of
     * one's own are set, so someone's own choice is kept.
     */
    suspend fun applyDefaultsM2Once(settings: tv.own.owntv.core.settings.SettingsRepository) {
        val p = prefs ?: return
        if (p.getBoolean(DEFAULTS_M2_KEY, false)) return
        val cfg = settings.metadataConfig()
        if (cfg.customServerUrl.isBlank() && cfg.tmdbApiKey.isBlank()) {
            settings.setMetadataServerUrl(GUAVA_METADATA_SERVER)
            rebuildTrendingSoon()
        }
        p.edit().putBoolean(DEFAULTS_M2_KEY, true).apply()
    }

    /**
     * After an update the trending row would otherwise wait for the next catalogue sync to try the relay;
     * this builds it once in the background for every playlist already added. A fresh install has no
     * playlist yet, and its first sync builds the row by itself.
     */
    private fun rebuildTrendingSoon() {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                val koin = org.koin.core.context.GlobalContext.get()
                val sources = koin.get<tv.own.owntv.core.database.dao.SourceDao>().observeAll().first()
                val trending = koin.get<tv.own.owntv.core.trending.TrendingRepository>()
                sources.forEach { source -> runCatching { trending.refresh(source.id) } }
            }
        }
    }

    /** Guavaplayer's accent on the phone too: « Chair de goyave » (mockup 14 B). */
    const val ACCENT_HEX = "#FF7F6E"

    /**
     * Guavaplayer's starting look on the phone, applied once per install (mockup 15): text at 115 % and the
     * « Chair de goyave » accent. Each is only set while it is still OwnTV's default, so a choice is kept.
     */
    suspend fun applyDefaultsOnce(settings: tv.own.owntv.core.settings.SettingsRepository) {
        applyDefaultsM2Once(settings)
        applyDefaultsM3Once(settings)
        val p = prefs ?: return
        if (p.getBoolean(DEFAULTS_M1_KEY, false)) return
        val fonts = settings.fontCustomization.first()
        if (fonts.sizePercent == tv.own.owntv.core.theme.UiFontScale.DEFAULT) {
            settings.setFontCustomization(fonts.copy(sizePercent = 115))
        }
        if (settings.customAccent.first().isBlank() && settings.accent.first() == tv.own.owntv.core.theme.AccentColor.TEAL) {
            settings.setCustomAccent(ACCENT_HEX)
        }
        p.edit().putBoolean(DEFAULTS_M1_KEY, true).apply()
    }

    // ---- Library filter (mockup 16): ticked languages and unticked genres, per profile and per tab. ----

    private fun langsKey(profileId: Long, series: Boolean) = "vod_langs_${profileId}_${if (series) "s" else "m"}"
    private fun genresOffKey(profileId: Long, series: Boolean) = "vod_genres_off_${profileId}_${if (series) "s" else "m"}"

    /** null until chosen: the Library then starts on French when the playlist has it. */
    fun vodLangs(profileId: Long, series: Boolean): Set<String>? = prefs?.getStringSet(langsKey(profileId, series), null)?.toSet()
    fun setVodLangs(profileId: Long, series: Boolean, langs: Set<String>) {
        prefs?.edit()?.putStringSet(langsKey(profileId, series), langs)?.apply()
    }
    fun vodGenresOff(profileId: Long, series: Boolean): Set<String> = prefs?.getStringSet(genresOffKey(profileId, series), null)?.toSet() ?: emptySet()
    fun setVodGenresOff(profileId: Long, series: Boolean, off: Set<String>) {
        prefs?.edit()?.putStringSet(genresOffKey(profileId, series), off)?.apply()
    }

    /** Emits on every change of the Library filter of [profileId]. */
    fun vodFilterChanges(profileId: Long): Flow<Int> = callbackFlow {
        val p = prefs
        var n = 0
        trySend(n)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != null && (key.startsWith("vod_langs_${profileId}_") || key.startsWith("vod_genres_off_${profileId}_"))) trySend(++n)
        }
        p?.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { p?.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** This phone's id towards Guavaplayer TV (mockup 21): random, made once, so the TV can remember it. */
    fun phoneId(): String {
        val p = prefs ?: return ""
        p.getString(PHONE_ID_KEY, null)?.let { return it }
        val id = java.util.UUID.randomUUID().toString()
        p.edit().putString(PHONE_ID_KEY, id).apply()
        return id
    }
    private const val PHONE_ID_KEY = "phone_id"
}
