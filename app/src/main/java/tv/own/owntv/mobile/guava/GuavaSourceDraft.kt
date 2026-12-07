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
        // Spaces never belong in an address; odd colons/slashes from some keyboards are made plain.
        if (raw.trim().startsWith("/")) return raw.trim() // a local file: left exactly as picked
        val s = raw.filterNot { it.isWhitespace() }.replace('\uFF1A', ':').replace('\uFF0F', '/').replace('\\', '/')
        if (s.isEmpty()) return s
        // "http:/x", "http//x", "http:x", "HTTPS:///x"… all become "http://x" / "https://x".
        val typed = TYPED_SCHEME.find(s)
        if (typed != null && (s.length > typed.value.length) && typed.value.length > typed.groupValues[1].length) {
            return typed.groupValues[1].lowercase() + "://" + s.substring(typed.value.length)
        }
        if (s.contains("://")) return s
        return "http://$s"
    }

    private val TYPED_SCHEME by lazy { Regex("^(https?)[:/]+", RegexOption.IGNORE_CASE) }
}
