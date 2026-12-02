package tv.own.owntv.mobile.guava

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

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

    /** Guavaplayer's accent on the phone too: « Chair de goyave » (mockup 14 B). */
    const val ACCENT_HEX = "#FF7F6E"

    /**
     * Guavaplayer's starting look on the phone, applied once per install (mockup 15): text at 115 % and the
     * « Chair de goyave » accent. Each is only set while it is still OwnTV's default, so a choice is kept.
     */
    suspend fun applyDefaultsOnce(settings: tv.own.owntv.core.settings.SettingsRepository) {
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
}
