package tv.own.owntv.mobile.guava

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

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
}
