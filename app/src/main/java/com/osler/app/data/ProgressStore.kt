package com.osler.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One question's review schedule. Mirrors the spaced-repetition model from MedOsArchive. */
data class Srs(
    val attempts: Int = 0,
    val lastAt: Long = 0L,
    val dueAt: Long = 0L,
    val intervalDays: Int = 0,
    val ease: Double = 2.5,
    val mastered: Boolean = false,
) {
    companion object { const val Day = 86_400_000L }
}

/**
 * Per-pack study progress on this device, keyed by install folder. Answered question ids are kept
 * as string sets in SharedPreferences, and every answered question also carries a small review
 * schedule: a wrong answer is due immediately, a right one pushes the due date out. That schedule
 * is what turns wrong attempts into flashcards — no card text is duplicated or fabricated.
 */
class ProgressStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("osler_progress", Context.MODE_PRIVATE)

    /** Bumped on every write so screens watching progress recompose instead of showing stale counts. */
    private var _revision by mutableStateOf(0)
    val revision: Int get() = _revision
    private fun changed() { _revision++ }

    fun answered(pack: String): Set<Int> = ints(prefs.getStringSet("answered_$pack", null))
    fun correct(pack: String): Set<Int> = ints(prefs.getStringSet("correct_$pack", null))

    /** Questions answered at least once whose latest answer was wrong. */
    fun incorrect(pack: String): Set<Int> = answered(pack) - correct(pack)

    fun answeredCount(pack: String): Int = answered(pack).size
    fun correctCount(pack: String): Int = correct(pack).size

    fun record(pack: String, questionId: Int, correctAnswer: Boolean, choiceId: Int? = null) {
        val now = System.currentTimeMillis()
        val prev = schedule(pack, questionId) ?: Srs()
        val next = if (correctAnswer) {
            val days = maxOf(1, if (prev.intervalDays == 0) 1 else prev.intervalDays * 2)
            Srs(prev.attempts + 1, now, now + days * Srs.Day, days, minOf(3.0, prev.ease + 0.1), prev.mastered && days >= 30)
        } else {
            // Wrong — whether from the Q-Bank or "Again" in flashcards — is due right now.
            // Wrong answers return to the comeback loop (never mastered by being wrong).
            Srs(prev.attempts + 1, now, now, 0, maxOf(1.3, prev.ease - 0.2), false)
        }
        val answeredKey = "answered_$pack"
        val correctKey = "correct_$pack"
        val answered = prefs.getStringSet(answeredKey, null)?.toMutableSet() ?: mutableSetOf()
        val correct = prefs.getStringSet(correctKey, null)?.toMutableSet() ?: mutableSetOf()
        answered += questionId.toString()
        if (correctAnswer) correct += questionId.toString() else correct -= questionId.toString()
        // commit() everywhere in this store: progress is study data and must survive an
        // immediate process kill / force-stop, which apply() would silently drop.
        prefs.edit().apply {
            putStringSet(answeredKey, answered)
            putStringSet(correctKey, correct)
            putString(srsKey(pack, questionId), encode(next))
            if (choiceId == null) remove(choiceKey(pack, questionId))
            else putString(choiceKey(pack, questionId), choiceId.toString())
        }.commit()
        changed()
    }

    /** The option the learner picked last, so a wrong answer can show "your answer". */
    fun choice(pack: String, questionId: Int): Int? = prefs.getString(choiceKey(pack, questionId), null)?.toIntOrNull()

    fun schedule(pack: String, questionId: Int): Srs? =
        prefs.getString(srsKey(pack, questionId), null)?.let(::decode)

    /** Answered questions whose schedule is due. Legacy wrong answers count as due; legacy correct ones don't flood the queue. */
    fun dueIds(pack: String, now: Long = System.currentTimeMillis()): List<Int> {
        val wrong = incorrect(pack)
        return answered(pack).filter { id ->
            val s = schedule(pack, id)
            when {
                s != null -> !s.mastered && s.dueAt <= now
                else -> id in wrong
            }
        }.sorted()
    }

    /** Due cards across every pack: (install folder, question id). */
    fun allDueIds(now: Long = System.currentTimeMillis()): List<Pair<String, Int>> {
        val packs = prefs.all.keys.mapNotNull { key ->
            if (key.startsWith("answered_")) key.removePrefix("answered_") else null
        }.toSet()
        return packs.flatMap { pack -> dueIds(pack, now).map { pack to it } }
    }

    /** Wrong answers that are not mastered (the comeback loop queue). */
    fun activeIncorrect(pack: String): Set<Int> =
        incorrect(pack).filter { schedule(pack, it)?.mastered != true }.toSet()

    /** Due now for comeback: wrong, not mastered, due. */
    fun comebackDueIds(pack: String, now: Long = System.currentTimeMillis()): List<Int> =
        activeIncorrect(pack).filter { val s = schedule(pack, it); s == null || s.dueAt <= now }.sorted()

    fun comebackDueCount(pack: String, now: Long = System.currentTimeMillis()): Int = comebackDueIds(pack, now).size

    /** Mark/unmark a missed question as mastered (suspended from the comeback loop). */
    fun setMastered(pack: String, questionId: Int, mastered: Boolean) {
        val current = schedule(pack, questionId) ?: return
        prefs.edit().putString(srsKey(pack, questionId), encode(current.copy(mastered = mastered))).commit()
        changed()
    }

    /** Subjects/systems the learner struggles with most (min 2 answered to avoid noise). */
    data class SubjectStat(val name: String, val answered: Int, val correct: Int) {
        val accuracy: Int get() = if (answered == 0) 0 else (correct * 100 / answered)
        val missed: Int get() = (answered - correct).coerceAtLeast(0)
    }

    fun weakestSubjects(
        pack: String,
        questions: List<PackQuestion>,
        limit: Int = 5,
        subjectNames: Map<Int, String> = emptyMap(),
    ): List<SubjectStat> {
        val answered = answered(pack)
        val correct = correct(pack)
        val bySubject = linkedMapOf<String, Pair<Int, Int>>()
        for (q in questions) {
            if (q.id !in answered) continue
            val subject = subjectNames[q.subjectId]?.takeIf { it.isNotBlank() } ?: "Subject ${q.subjectId}"
            val (a, c) = bySubject[subject] ?: (0 to 0)
            bySubject[subject] = (a + 1) to (c + if (q.id in correct) 1 else 0)
        }
        return bySubject.entries
            .map { (name, ac) -> SubjectStat(name, ac.first, ac.second) }
            .filter { it.answered >= 2 }
            .sortedWith(compareBy<SubjectStat> { it.accuracy }.thenByDescending { it.missed }.thenByDescending { it.answered })
            .take(limit)
    }

    fun clearWrong(pack: String) {
        val wrong = incorrect(pack)
        prefs.edit().apply {
            putStringSet("answered_$pack", (answered(pack) - wrong).map { it.toString() }.toSet())
            putStringSet("correct_$pack", (correct(pack) - wrong).map { it.toString() }.toSet())
            wrong.forEach { id ->
                remove(srsKey(pack, id))
                remove(choiceKey(pack, id))
            }
        }.commit()
        changed()
    }

    /** The bank the learner opened last; drives the Resume card on Home. */
    fun last(): String? = prefs.getString("last_folder", null)
    fun setLast(folder: String) { prefs.edit().putString("last_folder", folder).commit() }

    fun reset(pack: String) {
        prefs.edit().apply {
            remove("answered_$pack")
            remove("correct_$pack")
            prefs.all.keys.filter { it.startsWith("srs_${pack}_") || it.startsWith("choice_${pack}_") }.forEach { remove(it) }
        }.commit()
        changed()
    }

    /** Raw review schedules in a pack, for the JSON backup. */
    fun srsEntries(pack: String): Map<Int, String> {
        val prefix = "srs_${pack}_"
        return prefs.all.entries.mapNotNull { e ->
            val raw = e.value as? String ?: return@mapNotNull null
            if (!e.key.startsWith(prefix)) null
            else e.key.removePrefix(prefix).toIntOrNull()?.let { it to raw }
        }.toMap()
    }

    /** Last picked option per question, for the JSON backup. */
    fun choiceEntries(pack: String): Map<Int, Int> {
        val prefix = "choice_${pack}_"
        return prefs.all.entries.mapNotNull { e ->
            val raw = e.value as? String ?: return@mapNotNull null
            if (!e.key.startsWith(prefix)) return@mapNotNull null
            val id = e.key.removePrefix(prefix).toIntOrNull() ?: return@mapNotNull null
            raw.toIntOrNull()?.let { id to it }
        }.toMap()
    }

    /** Packs that have any progress recorded. */
    fun trackedPacks(): List<String> =
        prefs.all.keys.mapNotNull { if (it.startsWith("answered_")) it.removePrefix("answered_") else null }.sorted()

    /** Writes a pack's progress back from a JSON backup, replacing it when [replace] is set. */
    fun restorePack(
        pack: String,
        answered: Set<Int>,
        correct: Set<Int>,
        srs: Map<Int, String>,
        choices: Map<Int, Int>,
        replace: Boolean,
    ) {
        // Merge is the default: keep answers recorded on this device after the backup was taken.
        // Replace clears the pack's progress first. SRS/choices are keyed by id, so restoring a
        // backup's ids updates those keys without disturbing other questions in either mode.
        val mergedAnswered = if (replace) answered else answered + ints(prefs.getStringSet("answered_$pack", null))
        val mergedCorrect = if (replace) correct else correct + ints(prefs.getStringSet("correct_$pack", null))
        prefs.edit().apply {
            if (replace) {
                remove("answered_$pack")
                remove("correct_$pack")
                prefs.all.keys
                    .filter { it.startsWith("srs_${pack}_") || it.startsWith("choice_${pack}_") }
                    .forEach { remove(it) }
            }
            putStringSet("answered_$pack", mergedAnswered.map { it.toString() }.toSet())
            putStringSet("correct_$pack", mergedCorrect.map { it.toString() }.toSet())
            srs.forEach { (id, raw) -> putString(srsKey(pack, id), raw) }
            choices.forEach { (id, choice) -> putString(choiceKey(pack, id), choice.toString()) }
        }.commit()
        changed()
    }

    /** Snapshot hooks for atomic backup restore; prefs stay private to this store. */
    internal fun captureState() = PrefsSnapshot.capture(prefs)
    internal fun restoreState(snapshot: Map<String, Any?>) {
        check(PrefsSnapshot.restore(prefs, snapshot)) { "Could not roll back progress" }
        changed()
    }

    private fun srsKey(pack: String, id: Int) = "srs_${pack}_$id"
    private fun choiceKey(pack: String, id: Int) = "choice_${pack}_$id"

    /** attempts,lastAt,dueAt,intervalDays,ease*100[,mastered] (mastered optional for migration). */
    private fun encode(s: Srs): String =
        "${s.attempts},${s.lastAt},${s.dueAt},${s.intervalDays},${(s.ease * 100).toInt()},${if (s.mastered) 1 else 0}"

    private fun decode(raw: String): Srs? {
        val p = raw.split(',')
        if (p.size < 5) return null
        val attempts = p[0].toIntOrNull() ?: return null
        val lastAt = p[1].toLongOrNull() ?: return null
        val dueAt = p[2].toLongOrNull() ?: return null
        val interval = p[3].toIntOrNull() ?: return null
        val ease = p[4].toIntOrNull()?.div(100.0) ?: return null
        val mastered = p.getOrNull(5)?.toIntOrNull() == 1
        return Srs(attempts, lastAt, dueAt, interval, ease, mastered)
    }

    private fun ints(set: Set<String>?): Set<Int> =
        set?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet()
}
