package com.osler.app.data

import android.content.Context

/**
 * Local study extras: saved notes and bookmarks for questions and articles. Everything stays on
 * this device, keyed by pack folder + item id.
 */
class StudyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("osler_study", Context.MODE_PRIVATE)

    private fun marksKey(pack: String) = "marks_$pack"
    private fun noteKey(pack: String, item: String) = "note_${pack}_$item"

    fun isBookmarked(pack: String, item: String): Boolean =
        prefs.getStringSet(marksKey(pack), null)?.contains(item) ?: false

    fun setBookmarked(pack: String, item: String, on: Boolean) {
        val next = prefs.getStringSet(marksKey(pack), null)?.toMutableSet() ?: mutableSetOf()
        if (on) next += item else next -= item
        prefs.edit().putStringSet(marksKey(pack), next).apply()
    }

    fun bookmarkCount(pack: String): Int = prefs.getStringSet(marksKey(pack), null)?.size ?: 0

    fun note(pack: String, item: String): String = prefs.getString(noteKey(pack, item), "").orEmpty()

    /** Every written note in a pack, as item key to note text. */
    fun notes(pack: String): List<Pair<String, String>> {
        val prefix = "note_${pack}_"
        return prefs.all.entries
            .mapNotNull { e ->
                val text = e.value as? String
                if (text.isNullOrBlank() || !e.key.startsWith(prefix)) null
                else e.key.removePrefix(prefix) to text
            }
            .sortedBy { it.first }
    }

    /** Bookmarked item keys in a pack. */
    fun bookmarks(pack: String): List<String> =
        prefs.getStringSet(marksKey(pack), null)?.sorted().orEmpty()

    fun setNote(pack: String, item: String, text: String) {
        val key = noteKey(pack, item)
        prefs.edit().apply { if (text.isBlank()) remove(key) else putString(key, text.trim()) }.apply()
    }

    // ---- Highlights: sentences the learner marked in a question stem or article ----
    private fun hlKey(pack: String, item: String) = "hl_${pack}_$item"

    fun highlights(pack: String, item: String): Set<String> = prefs.getStringSet(hlKey(pack, item), null) ?: emptySet()

    fun toggleHighlight(pack: String, item: String, sentence: String) {
        val next = highlights(pack, item).toMutableSet()
        if (!next.remove(sentence)) next += sentence
        prefs.edit().apply { if (next.isEmpty()) remove(hlKey(pack, item)) else putStringSet(hlKey(pack, item), next) }.apply()
    }

    /** Every highlight in a pack as (item key, sentence). */
    fun allHighlights(pack: String): List<Pair<String, String>> {
        val prefix = "hl_${pack}_"
        return prefs.all.entries.flatMap { e ->
            val set = e.value as? Set<*>
            if (set == null || !e.key.startsWith(prefix)) emptyList()
            else set.filterIsInstance<String>().map { e.key.removePrefix(prefix) to it }
        }.sortedBy { it.first }
    }
}
