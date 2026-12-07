package tv.own.owntv.mobile.guava

import tv.own.owntv.mobile.ui.setup.SourceFormValues

/**
 * Guavaplayer: what was typed in the "add a playlist" form at the last Start import, kept in memory only
 * (never written to disk) so that coming back after a failed import (wrong password, address…) finds the
 * form filled instead of empty. Cleared as soon as an import succeeds.
 */
object GuavaSourceDraft {
    @Volatile var last: SourceFormValues? = null
        private set

    fun save(values: SourceFormValues) { last = values }

    fun clear() { last = null }

    /**
     * An address typed without "http://" or "https://" gets "http://" in front, so nobody has to type it.
     * Blank text and local files ("/data/…") are left as they are.
     */
    fun withScheme(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty() || s.startsWith("/") || s.contains("://")) return s
        return "http://$s"
    }
}
