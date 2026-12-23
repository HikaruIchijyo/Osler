package com.osler.app.data

/** Pure, offline text helpers for module search indexing/ranking (no Android deps). */
object SearchText {
    fun normalize(s: String): String =
        s.lowercase()
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    fun tokens(query: String, max: Int = 8): List<String> =
        normalize(query).split(' ').filter { it.length >= 2 }.distinct().take(max)

    fun snippet(body: String, tokens: List<String>, maxLen: Int = 180): String {
        val clean = body.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isBlank()) return ""
        val lower = clean.lowercase()
        val idx = tokens.firstNotNullOfOrNull { t -> lower.indexOf(t).takeIf { it >= 0 } } ?: 0
        val start = (idx - 40).coerceAtLeast(0)
        val end = (start + maxLen).coerceAtMost(clean.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < clean.length) "…" else ""
        return prefix + clean.substring(start, end).trim() + suffix
    }

    /** Score a normalized candidate against normalized query tokens. Higher = better. */
    fun score(tokens: List<String>, titleNorm: String, bodyNorm: String, tagsNorm: String, specialtyNorm: String, phraseNorm: String): Int {
        var score = 0
        for (t in tokens) {
            if (titleNorm.contains(t)) score += 8
            if (specialtyNorm.contains(t)) score += 6 // specialty/tag prior
            if (tagsNorm.contains(t)) score += 5
            if (bodyNorm.contains(t)) score += 2
            if (titleNorm.startsWith(t)) score += 3
        }
        if (score <= 0) return 0
        if (tokens.size > 1 && titleNorm.contains(phraseNorm)) score += 6
        if (tokens.size > 1 && bodyNorm.contains(phraseNorm)) score += 2
        return score
    }
}
