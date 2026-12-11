package com.osler.app.data

/**
 * Export questions as an Anki deck.
 *
 * Anki's **File › Import** with the *Basic* note type, **Tab** separator and *Allow HTML* checked
 * imports one note per line as `Front<TAB>Back<TAB>Tags`. That plain-text interchange format keeps
 * the export offline: no `.apkg` binary, no Anki install, no account.
 *
 * Tabs and newlines cannot appear inside a field, so newlines become `<br>` and tabs a space.
 * Ported from MedOsArchive's `AnkiExport` (MIT), adapted to [PackQuestion].
 */
object AnkiExport {

    data class Deck(val fileName: String, val text: String, val noteCount: Int)

    /**
     * Build one deck. [stamp] is supplied by the caller so the file name is stable in tests.
     * When [onlyIds] is given, only those questions become cards (a wrong-answer deck), and the
     * cards get an extra `wrong` tag so Anki can filter them later.
     */
    fun build(
        bank: String,
        questions: List<PackQuestion>,
        stamp: String,
        onlyIds: Set<Int>? = null,
    ): Deck {
        val bankTag = QuestionExport.slug(bank)
        val selected = if (onlyIds == null) questions else questions.filter { it.id in onlyIds }
        val lines = selected.mapNotNull { q ->
            val front = buildString {
                append(field(q.stem))
                if (q.options.isNotEmpty()) {
                    append("<br><br>Options:")
                    q.options.forEachIndexed { i, option ->
                        append("<br>").append(QuestionExport.letter(i)).append(". ").append(field(option))
                    }
                }
            }
            val back = buildString {
                val correct = q.options.getOrNull(q.correctIndex)?.let { field(it) }
                append("Correct: ").append(QuestionExport.letter(q.correctIndex))
                if (!correct.isNullOrEmpty()) append(". ").append(correct)
                if (q.explanation.isNotBlank()) append("<br><br>Explanation: ").append(field(q.explanation))
            }
            val tags = buildList {
                add("osler")
                if (bankTag.isNotBlank()) add(bankTag)
                if (onlyIds != null) add("wrong")
            }.joinToString(" ")
            listOf(front, back, tags).joinToString("\t")
        }.filter { it.isNotBlank() }

        val suffix = if (onlyIds == null) "" else "wrong-"
        return Deck(
            fileName = "osler-${QuestionExport.slug(bank)}-anki-$suffix$stamp.txt",
            text = lines.joinToString("\n"),
            noteCount = lines.size,
        )
    }

    /** One field: a single logical line, no literal tab, HTML line breaks preserved. */
    private fun field(raw: String): String = raw
        .replace("\r\n", "\n").replace('\r', '\n')
        .replace('\t', ' ')
        .replace("\n", "<br>")
        .trim()
}
