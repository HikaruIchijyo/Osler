package com.osler.app.data

/**
 * Links shown in an answer review: the explicit `refs` of a question plus a local heuristic
 * (same subject/system, or questions sharing at least two significant stem tokens).
 */
object QuestionLinks {

    data class Related(val id: Int, val label: String, val source: String)

    /**
     * Up to [max] links for [question]. Explicit refs come first (in stored order, deduped),
     * then heuristic matches from [pool] (deduped, capped at [max]).
     */
    fun related(
        question: PackQuestion,
        pool: List<PackQuestion>,
        explicit: Map<Int, List<Int>>,
        max: Int = 3,
    ): List<Related> {
        val out = LinkedHashMap<Int, Related>()
        val add = { id: Int ->
            if (id > 0 && id != question.id && id !in out.keys) {
                val q = pool.firstOrNull { it.id == id }
                if (q != null) out[id] = Related(id, displayLabel(q), "linked")
            }
        }
        (explicit[question.id] ?: emptyList()).forEach { add(it) }
        if (out.size < max) {
            for (q in pool) {
                if (out.size >= max) break
                if (q.id == question.id || q.id in out.keys) continue
                val sameSubject = question.subjectId > 0 && q.subjectId == question.subjectId
                val sameSystem = question.systemId > 0 && q.systemId == question.systemId
                if (!sameSubject && !sameSystem && sharedTokens(q.stem, question.stem) < 2) continue
                out[q.id] = Related(q.id, displayLabel(q), "matched")
            }
        }
        return out.values.toList()
    }

    private fun displayLabel(q: PackQuestion): String {
        val label = q.title.ifBlank { q.stem }.ifBlank { "Question ${q.id}" }
        return label
    }

    /** Number of words shared by the stems (case-insensitive, punctuation split). */
    private fun sharedTokens(a: String, b: String): Int {
        val ta = a.split(Regex("[^\\p{L}\\p{N}]+")).map { it.lowercase() }.filter { it.isNotBlank() }.toSet()
        val tb = b.split(Regex("[^\\p{L}\\p{N}]+")).map { it.lowercase() }.filter { it.isNotBlank() }.toSet()
        var n = 0
        for (t in ta) {
            if (t in tb) n++
        }
        return n
    }
}
