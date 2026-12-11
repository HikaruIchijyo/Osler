package com.osler.app.data

/**
 * Shapes a pack's questions into the plain text that the PDF and Anki writers consume.
 *
 * Kept free of Android types so the formatting (letters, wrapping-friendly ASCII, file slugs) can be
 * unit-tested on the JVM and reused by both exporters.
 */
object QuestionExport {

    /** `0` → `A`, `25` → `Z`, then `27`, `28`… for the rare bank with more than 26 options. */
    fun letter(index: Int): String = if (index in 0..25) ('A' + index).toString() else "${index + 1}"

    /** A lowercase `[a-z0-9_]` slug for file names, capped so the name stays manageable. */
    fun slug(raw: String): String = raw.lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .take(40)
        .ifEmpty { "export" }

    /**
     * Replace the characters Helvetica's WinAnsi text cannot show with readable ASCII, so a `≥` does
     * not become a bare `?` in an exported page. Anything still outside ASCII is handled at print
     * time by [PdfExport].
     */
    fun ascii(raw: String): String = buildString(raw.length) {
        for (c in raw) when (c) {
            '×' -> append("x")
            '÷' -> append("/")
            '–', '—', '‑', '−' -> append("-")
            '‘', '’', '‚', '′' -> append("'")
            '“', '”', '„', '″' -> append("\"")
            '…' -> append("...")
            '≥' -> append(">=")
            '≤' -> append("<=")
            '≠' -> append("!=")
            '≈' -> append("~")
            '±' -> append("+/-")
            '°' -> append(" deg")
            'µ', 'μ' -> append("u")
            '→' -> append("->")
            '←' -> append("<-")
            '↑' -> append("^")
            '↓' -> append("v")
            '•', '·' -> append("*")
            '½' -> append("1/2")
            '¼' -> append("1/4")
            '¾' -> append("3/4")
            '\u00A0' -> append(' ')
            else -> append(c)
        }
    }

    /**
     * One question as a printable block: stem, numbered options, the answer and the explanation.
     * [number] restarts per exported file so a printed set is easy to follow.
     */
    fun block(number: Int, q: PackQuestion): String = buildString {
        append("$number. ").append(q.stem.trim())
        if (q.options.isNotEmpty()) {
            append("\n\n")
            q.options.forEachIndexed { i, option ->
                append("    ").append(letter(i)).append(". ").append(option.trim()).append('\n')
            }
        }
        val correct = q.options.getOrNull(q.correctIndex)?.trim().orEmpty()
        append("\nAnswer: ").append(letter(q.correctIndex))
        if (correct.isNotEmpty()) append(". ").append(correct)
        if (q.explanation.isNotBlank()) append("\n\nExplanation: ").append(q.explanation.trim())
    }

    fun blocks(questions: List<PackQuestion>): List<String> =
        questions.mapIndexed { i, q -> block(i + 1, q) }

    /** `2026-12-11` without `java.time` (minSdk 24 has no desugared `LocalDate`). */
    fun stamp(now: Long = System.currentTimeMillis()): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
}
