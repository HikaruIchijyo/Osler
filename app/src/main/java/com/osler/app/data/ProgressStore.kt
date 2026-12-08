package com.osler.app.data

import android.content.Context

/**
 * Per-pack study progress on this device, keyed by install folder. Answered question ids are kept
 * as string sets in SharedPreferences so the shelf and bank lists can show real counts.
 */
class ProgressStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("osler_progress", Context.MODE_PRIVATE)

    fun answered(pack: String): Set<Int> = ints(prefs.getStringSet("answered_$pack", null))
    fun correct(pack: String): Set<Int> = ints(prefs.getStringSet("correct_$pack", null))

    /** Questions answered at least once whose latest answer was wrong. */
    fun incorrect(pack: String): Set<Int> = answered(pack) - correct(pack)

    fun answeredCount(pack: String): Int = answered(pack).size
    fun correctCount(pack: String): Int = correct(pack).size

    fun record(pack: String, questionId: Int, correctAnswer: Boolean) {
        val answeredKey = "answered_$pack"
        val correctKey = "correct_$pack"
        val answered = prefs.getStringSet(answeredKey, null)?.toMutableSet() ?: mutableSetOf()
        val correct = prefs.getStringSet(correctKey, null)?.toMutableSet() ?: mutableSetOf()
        answered += questionId.toString()
        if (correctAnswer) correct += questionId.toString() else correct -= questionId.toString()
        prefs.edit().putStringSet(answeredKey, answered).putStringSet(correctKey, correct).apply()
    }

    /** The bank the learner opened last; drives the Resume card on Home. */
    fun last(): String? = prefs.getString("last_folder", null)
    fun setLast(folder: String) { prefs.edit().putString("last_folder", folder).apply() }

    fun reset(pack: String) {
        prefs.edit().remove("answered_$pack").remove("correct_$pack").apply()
    }

    private fun ints(set: Set<String>?): Set<Int> =
        set?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet()
}
