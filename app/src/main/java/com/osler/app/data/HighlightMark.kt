package com.osler.app.data

import org.json.JSONObject

/**
 * A single highlight anchored to the exact selected text. [start]/[end] are character offsets in
 * the original text, [before]/[after] are small context windows so the mark can be re-located if
 * offsets drift. Legacy highlights (whole sentences stored as plain strings) decode with
 * [start] = -1 and are matched by [text] only.
 */
data class HighlightMark(
    val text: String,
    val start: Int = -1,
    val end: Int = -1,
    val before: String = "",
    val after: String = "",
    /** Highlight palette id; -1 keeps the legacy accent tint for marks saved before colours. */
    val colorId: Int = -1,
) {
    val isLegacy: Boolean get() = start < 0 || end <= start

    fun sameAnchor(other: HighlightMark): Boolean =
        !isLegacy && !other.isLegacy && start == other.start && end == other.end && text == other.text

    fun encode(): String {
        if (isLegacy) return text
        return JSONObject()
            .put("t", text)
            .put("s", start)
            .put("e", end)
            .put("b", before)
            .put("a", after)
            .put("c", colorId)
            .toString()
    }

    companion object {
        private const val CTX = 18

        fun decode(raw: String): HighlightMark? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            if (!s.startsWith("{")) return HighlightMark(text = raw) // legacy plain sentence
            return runCatching {
                val o = JSONObject(s)
                HighlightMark(
                    text = o.optString("t"),
                    start = o.optInt("s", -1),
                    end = o.optInt("e", -1),
                    before = o.optString("b"),
                    after = o.optString("a"),
                    colorId = o.optInt("c", -1),
                )
            }.getOrNull()?.takeIf { it.text.isNotBlank() }
        }

        fun legacy(text: String): HighlightMark = HighlightMark(text = text)

        /** Builds an anchored mark for [selected] found at [start] inside [full]. */
        fun anchor(full: String, start: Int, end: Int, colorId: Int = -1): HighlightMark {
            val safeStart = start.coerceIn(0, full.length)
            val safeEnd = end.coerceIn(safeStart, full.length)
            val text = full.substring(safeStart, safeEnd)
            val before = full.substring((safeStart - CTX).coerceAtLeast(0), safeStart)
            val after = full.substring(safeEnd, (safeEnd + CTX).coerceAtMost(full.length))
            return HighlightMark(text = text, start = safeStart, end = safeEnd, before = before, after = after, colorId = colorId)
        }

        /** Resolves a mark to a range in [full], or null if it can't be located. */
        fun resolve(full: String, mark: HighlightMark): IntRange? {
            if (mark.text.isEmpty()) return null
            if (!mark.isLegacy) {
                // Exact offset match first.
                if (mark.end <= full.length && full.substring(mark.start, mark.end) == mark.text) {
                    return mark.start until mark.end
                }
                // Context-guided search near the original offset.
                val windowStart = (mark.start - 120).coerceAtLeast(0)
                val windowEnd = (mark.end + 120).coerceAtMost(full.length)
                findByContext(full, mark, windowStart, windowEnd)?.let { return it }
            }
            // Fallback: unique/first match by text + context (legacy or drifted).
            return findByContext(full, mark, 0, full.length)
                ?: full.indexOf(mark.text).takeIf { it >= 0 }?.let { it until (it + mark.text.length) }
        }

        private fun findByContext(full: String, mark: HighlightMark, from: Int, to: Int): IntRange? {
            if (from >= to || mark.text.isEmpty()) return null
            var searchFrom = from
            var best: IntRange? = null
            var bestScore = -1
            while (true) {
                val idx = full.indexOf(mark.text, searchFrom)
                if (idx < 0 || idx >= to) break
                val end = idx + mark.text.length
                var score = 0
                if (mark.before.isNotEmpty()) {
                    val before = full.substring((idx - mark.before.length).coerceAtLeast(0), idx)
                    if (before == mark.before) score += 2 else if (before.endsWith(mark.before.takeLast(8))) score += 1
                }
                if (mark.after.isNotEmpty()) {
                    val after = full.substring(end, (end + mark.after.length).coerceAtMost(full.length))
                    if (after == mark.after) score += 2 else if (after.startsWith(mark.after.take(8))) score += 1
                }
                if (!mark.isLegacy && kotlin.math.abs(idx - mark.start) < 40) score += 1
                if (score > bestScore) { bestScore = score; best = idx until end }
                if (score >= 4) return best
                searchFrom = idx + 1
            }
            // Accept a plain-text match when no context exists (legacy).
            if (best != null && (mark.before.isEmpty() && mark.after.isEmpty())) return best
            return if (bestScore > 0) best else null
        }
    }
}

/**
 * Toggles the highlight for the exact range [start, end) of [text]: removes the existing mark
 * for that range when present, otherwise adds it. The chip and the selection tooltip share this
 * so "Highlight" on a marked selection removes the mark instead of duplicating it.
 */
fun toggleHighlight(marks: Set<HighlightMark>, text: String, start: Int, end: Int, colorId: Int = -1): Set<HighlightMark> {
    if (end <= start) return marks
    val target = start until end
    val hit = marks.filter { m -> HighlightMark.resolve(text, m)?.let { it == target } == true }
    if (hit.isNotEmpty()) return marks - hit.toSet()
    return marks + HighlightMark.anchor(text, start, end, colorId)
}
