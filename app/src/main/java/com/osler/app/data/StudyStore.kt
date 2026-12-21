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
        // commit() for every write here: notes, highlights and bookmarks are study data and
        // must survive an immediate process kill, which apply() would silently drop.
        prefs.edit().putStringSet(marksKey(pack), next).commit()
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
        // Bound and validate whatever reaches storage: editors, autosave and restored backups all
        // pass through here, so a malformed image token can never grow unbounded or hijack a note.
        val safe = sanitizeNoteText(text)
        prefs.edit().apply { if (safe.isBlank()) remove(key) else putString(key, safe) }.commit()
    }

    // ---- Highlights: text ranges the learner marked in a stem or article ----
    // Entries are JSON anchors {"t":text,"s":start,"e":end,"b":before,"a":after}; legacy
    // entries are plain sentence strings. Anchors pin the exact occurrence so repeated text
    // is not all highlighted.
    private fun hlKey(pack: String, item: String) = "hl_${pack}_$item"

    fun highlights(pack: String, item: String): Set<HighlightMark> =
        (prefs.getStringSet(hlKey(pack, item), null) ?: emptySet()).mapNotNull { HighlightMark.decode(it) }.toSet()

    /** Legacy sentence-string view kept for one backup/restore cycle. */
    fun highlightSentences(pack: String, item: String): Set<String> = highlights(pack, item).map { it.text }.toSet()

    fun toggleHighlight(pack: String, item: String, mark: HighlightMark) {
        val next = (prefs.getStringSet(hlKey(pack, item), null) ?: emptySet()).toMutableSet()
        val encoded = mark.encode()
        // Match by anchor (same range/occurrence) or by legacy plain string of the same text.
        val existing = next.firstOrNull { raw ->
            val h = HighlightMark.decode(raw)
            h != null && (h.sameAnchor(mark) || (h.isLegacy && h.text == mark.text))
        }
        if (existing != null) next.remove(existing) else next += encoded
        prefs.edit().apply { if (next.isEmpty()) remove(hlKey(pack, item)) else putStringSet(hlKey(pack, item), next) }.commit()
    }

    /** Replaces every mark on an item, used by the exact-selection editor. */
    fun setHighlights(pack: String, item: String, marks: Set<HighlightMark>) {
        val encoded = marks.mapNotNull { it.encode().takeIf { s -> s.isNotBlank() } }.toSet()
        prefs.edit().apply {
            if (encoded.isEmpty()) remove(hlKey(pack, item)) else putStringSet(hlKey(pack, item), encoded)
        }.commit()
    }

    /** Convenience for old callers: toggles a plain sentence (legacy anchor). */
    fun toggleHighlight(pack: String, item: String, sentence: String) {
        toggleHighlight(pack, item, HighlightMark.legacy(sentence))
    }

    /** Writes bookmarks, notes, highlights and the resume point back from a JSON backup. */
    fun restorePack(
        pack: String,
        bookmarks: List<String>,
        notes: Map<String, String>,
        highlights: Map<String, Set<String>>,
        lastDoc: Int?,
        lastDocTitle: String,
        replace: Boolean,
    ) {
        val edit = prefs.edit()
        if (replace) {
            prefs.all.keys
                .filter {
                    it == marksKey(pack) ||
                        it.startsWith("note_${pack}_") ||
                        it.startsWith("hl_${pack}_") ||
                        it == "last_doc_$pack" ||
                        it == "last_doc_title_$pack"
                }
                .forEach { edit.remove(it) }
        }
        if (bookmarks.isNotEmpty()) {
            // Merge adds to bookmarks made since the backup; replace clears them first (above).
            val merged = if (replace) bookmarks.toSet()
            else bookmarks.toSet() + (prefs.getStringSet(marksKey(pack), null) ?: emptySet())
            edit.putStringSet(marksKey(pack), merged)
        }
        notes.forEach { (item, text) ->
            // "Merge keeps what is already on this device": never overwrite a note written
            // locally after the backup was taken. Replace cleared these keys above.
            if (!replace && prefs.contains(noteKey(pack, item))) return@forEach
            val safe = sanitizeNoteText(text)
            if (safe.isNotBlank()) edit.putString(noteKey(pack, item), safe)
        }
        highlights.forEach { (item, sentences) ->
            if (!replace && prefs.contains(hlKey(pack, item))) return@forEach
            val marks = sentences.mapNotNull { HighlightMark.decode(it)?.encode() }.toSet()
            if (marks.isNotEmpty()) edit.putStringSet(hlKey(pack, item), marks)
        }
        if (lastDoc != null && (replace || !prefs.contains("last_doc_$pack"))) {
            edit.putInt("last_doc_$pack", lastDoc).putString("last_doc_title_$pack", lastDocTitle)
        }
        edit.commit()
    }

    /** Snapshot hooks for atomic backup restore; prefs stay private to this store. */
    internal fun captureState() = PrefsSnapshot.capture(prefs)
    internal fun restoreState(snapshot: Map<String, Any?>) {
        check(PrefsSnapshot.restore(prefs, snapshot)) { "Could not roll back study data" }
    }

    // ---- Resume: the last article opened in a pack ----
    fun lastDoc(pack: String): Int? = prefs.getInt("last_doc_$pack", 0).takeIf { it > 0 }
    fun lastDocTitle(pack: String): String = prefs.getString("last_doc_title_$pack", "").orEmpty()
    fun setLastDoc(pack: String, docId: Int, title: String) {
        prefs.edit().putInt("last_doc_$pack", docId).putString("last_doc_title_$pack", title).commit()
    }

    /** Every highlight in a pack as (item key, mark). */
    fun allHighlights(pack: String): List<Pair<String, HighlightMark>> {
        val prefix = "hl_${pack}_"
        return prefs.all.entries.flatMap { e ->
            val set = e.value as? Set<*>
            if (set == null || !e.key.startsWith(prefix)) emptyList()
            else set.filterIsInstance<String>().mapNotNull { raw ->
                HighlightMark.decode(raw)?.let { e.key.removePrefix(prefix) to it }
            }
        }.sortedBy { it.first }
    }
}
