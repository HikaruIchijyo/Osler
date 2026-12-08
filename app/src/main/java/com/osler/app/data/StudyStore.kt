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
}
