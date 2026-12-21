package com.osler.app.data

import android.content.Context

/**
 * Global-search terms the user actually ran, newest first. Kept on this device in
 * SharedPreferences so the empty search screen can offer them again after a restart.
 * Terms are single-line (the search field is single-line), so a newline-separated value is enough —
 * no JSON parser is needed on the cold-start path.
 */
class SearchHistoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("osler_search_history", Context.MODE_PRIVATE)

    fun all(): List<String> = prefs.getString(KEY, null)
        ?.split('\n')
        ?.map { it.trim() }
        ?.filter { it.length >= MIN_LENGTH }
        ?.take(MAX)
        ?: emptyList()

    /** Records a settled query. A longer form of a recent term replaces its own prefix. */
    fun add(term: String) {
        val q = term.trim()
        if (q.length < MIN_LENGTH) return
        val kept = all().toMutableList()
        kept.removeAll { other -> q.startsWith(other, ignoreCase = true) || other.startsWith(q, ignoreCase = true) }
        kept.removeAll { it.equals(q, ignoreCase = true) }
        kept.add(0, q)
        val next = kept.take(MAX)
        // commit(): a settled search must survive an immediate process kill.
        prefs.edit().putString(KEY, next.joinToString("\n")).commit()
        AppLog.i("Search", "Saved recent search", "q=$q count=${next.size}")
    }

    fun remove(term: String) {
        val q = term.trim()
        val next = all().filterNot { it.equals(q, ignoreCase = true) }
        prefs.edit().putString(KEY, next.joinToString("\n")).commit()
        AppLog.i("Search", "Removed recent search", "q=$q count=${next.size}")
    }

    fun clear() {
        prefs.edit().remove(KEY).commit()
        AppLog.i("Search", "Cleared recent searches")
    }

    private companion object {
        const val KEY = "recent"
        const val MIN_LENGTH = 2
        const val MAX = 8
    }
}
