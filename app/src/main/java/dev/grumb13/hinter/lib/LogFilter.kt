package dev.grumb13.hinter.lib

import java.util.Locale

/**
 * 1.7.0: the Logs page's level and search filter. Pure, so it runs on the page's
 * background thread (every key press used to walk the whole log on the UI thread)
 * and is unit-tested. Keys are "yyyy-MM-dd HH:mm:ss.SSS|level".
 */
object LogFilter {
    fun apply(logs: Map<String, String>, level: Logging.Level?, query: String): Map<String, String> {
        val q = query.lowercase(Locale.ROOT)
        if (level == null && q.isEmpty()) return logs
        return logs.filter { (k, v) ->
            (level == null || levelOf(k) == level) &&
                (q.isEmpty() || v.lowercase(Locale.ROOT).contains(q) || k.lowercase(Locale.ROOT).contains(q))
        }
    }

    private fun levelOf(key: String): Logging.Level? {
        val sep = key.lastIndexOf('|')
        return if (sep >= 0) Logging.Level.fromKey(key.substring(sep + 1)) else null
    }
}
