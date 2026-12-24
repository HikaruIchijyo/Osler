package com.osler.app.data

import android.content.Context

/**
 * Bounded, on-device retrieval for the AI assistant.
 *
 * The only material this ever returns comes from the one pack the user currently has open.
 * It performs no network calls and exposes no model-driven tools, so a prompt inside a pack
 * cannot reach any other module, the user's notes, or the outside world.
 */
object AiContext {
    const val MAX_CONTEXT_CHARS = 4_000
    const val MAX_QUESTION_CHARS = 1_200

    fun build(context: Context, folder: String, qid: Int? = null, docId: Int? = null): String {
        if (folder.isBlank()) return ""
        return try {
            val pack = PackStore(context).find(folder) ?: return ""
            val repo = PackRepository(context)
            val parts = mutableListOf<String>()
            parts += "Module: ${clip(pack.title, 120)}"
            val kind = PackCatalog.kindOf(pack, repo)
            when {
                qid != null && qid > 0 -> {
                    val q = repo.questions(pack, questionIds = listOf(qid)).firstOrNull()
                    if (q != null) {
                        parts += "Question: ${clip(q.stem, 1_000)}"
                        if (q.options.isNotEmpty()) {
                            val correct = q.options.getOrNull(q.correctIndex).orEmpty()
                            parts += "Correct answer: ${clip(correct, 300)}"
                        }
                        if (q.explanation.isNotBlank()) {
                            parts += "Pack explanation: ${clip(q.explanation, 1_600)}"
                        }
                    }
                }
                docId != null && docId > 0 -> {
                    val isLexi = repo.isLexiDatabase(pack)
                    if (isLexi) {
                        val drug = repo.drugMonograph(pack, docId)
                        parts += "Drug monograph: ${clip(drug.title, 160)}"
                        if (drug.chapter.isNotBlank()) parts += "Chapter: ${clip(drug.chapter, 160)}"
                        val body = drug.sections.joinToString("\n\n") { s ->
                            buildString {
                                if (s.label.isNotBlank()) append(s.label).append(": ")
                                append(s.body)
                            }
                        }
                        if (body.isNotBlank()) parts += clip(body, MAX_CONTEXT_CHARS)
                    } else {
                        val doc = repo.libraryDoc(pack, docId)
                        parts += "Article: ${clip(doc.title, 160)}"
                        if (doc.body.isNotBlank()) parts += clip(doc.body, MAX_CONTEXT_CHARS)
                    }
                }
                else -> {
                    val isLexi = repo.isLexiDatabase(pack)
                    when {
                        kind.isBank -> {
                            val names = repo.subjects(pack).take(20).joinToString(", ") { it.name }
                            if (names.isNotBlank()) parts += "Topics in this module: ${clip(names, 600)}"
                        }
                        kind.isFlashcards -> {
                            val cards = repo.flashcards(pack).take(12)
                            if (cards.isNotEmpty()) {
                                parts += "Flashcard deck excerpt:"
                                cards.forEachIndexed { i, c ->
                                    parts += "${i + 1}. Q: ${clip(c.front, 220)}\nA: ${clip(c.back, 320)}"
                                }
                            }
                        }
                        isLexi -> {
                            val names = repo.drugChapters(pack).take(20).map { it.title }.filter { it.isNotBlank() }
                            if (names.isNotEmpty()) parts += "Drug chapters in this module: ${clip(names.joinToString(", "), 600)}"
                        }
                        kind.isLibrary -> {
                            val entries = repo.libraryEntries(pack).take(20).joinToString(", ") { it.name }
                            if (entries.isNotBlank()) parts += "Topics in this module: ${clip(entries, 600)}"
                        }
                    }
                }
            }
            clip(parts.joinToString("\n\n"), MAX_CONTEXT_CHARS)
        } catch (t: Throwable) {
            AppLog.e("AI", "Could not prepare module context", "reason=${t.javaClass.simpleName}")
            ""
        }
    }

    /** Keeps a bounded excerpt and strips marker-like syntax that could confuse prompt delimiting. */
    fun clip(raw: String, max: Int): String = raw
        .replace("<<<", "‹").replace(">>>", "›")
        .replace("###", "—")
        .take(max)
        .trim()
}
