package com.osler.app.data

import com.osler.app.ui.theme.AppSettings
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/** Deterministic local Question of the Day selection + exam-plan calculations. */
object StudyInsights {

    data class Qotd(
        val folder: String,
        val questionId: Int,
        val bankTitle: String,
        val totalCandidates: Int,
        val label: String = "",
    )

    fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

    /**
     * Picks one question deterministically for [epochDay] from enabled qbank packs.
     * Keeps today's saved selection stable, and avoids repeating the previous day's
     * question only when the stored selection is actually from the previous day.
     */
    /**
     * Picks one question deterministically for [epochDay] from enabled qbank packs.
     * Does not load question bodies; uses counts and one targeted row lookup.
     */
    fun questionOfDay(
        rows: List<CatalogRow>,
        settings: AppSettings,
        epochDay: Long = todayEpochDay(),
        countFor: (CatalogRow) -> Int,
        refAt: (CatalogRow, Int) -> PackRepository.QuestionRef?,
        refById: (CatalogRow, Int) -> PackRepository.QuestionRef?,
        seenKeys: Set<String> = emptySet(),
    ): Qotd? {
        val selected = selectedExamBanks(rows, settings)
        val qbanks = selected.filter { it.kind == PackKind.QBank && it.total > 0 }
        if (qbanks.isEmpty()) return null

        // Same-day selection must stay stable (including after it is saved/clicked).
        if (settings.qotdDateEpochDay == epochDay && settings.qotdQuestionId > 0 && settings.qotdPack.isNotBlank()) {
            val savedRow = qbanks.firstOrNull { it.pack.folderName == settings.qotdPack }
            if (savedRow != null) {
                val ref = runCatching { refById(savedRow, settings.qotdQuestionId) }.getOrNull()
                if (ref != null) {
                    val total = qbanks.sumOf { runCatching { countFor(it).coerceAtLeast(0) }.getOrDefault(0) }
                    return Qotd(savedRow.pack.folderName, ref.id, savedRow.pack.title, total, ref.title.ifBlank { ref.stemPreview.ifBlank { "Question ${ref.id}" } })
                }
            }
        }

        val counts = qbanks.map { row -> row to runCatching { countFor(row).coerceAtLeast(0) }.getOrDefault(0) }.filter { it.second > 0 }
        val total = counts.sumOf { it.second }
        if (total <= 0) return null
        val prevKey = if (settings.qotdDateEpochDay == epochDay - 1 && settings.qotdQuestionId > 0 && settings.qotdPack.isNotBlank()) {
            "${settings.qotdPack}#${settings.qotdQuestionId}"
        } else null
        // No-repeat: skip previously seen questions when pool is not exhausted.
        val avoid = if (seenKeys.isNotEmpty() && seenKeys.size < total) seenKeys else emptySet()
        val seed = epochDay
        var global = positiveMod(seed.hashMix(), total)
        repeat((total + 8).coerceAtMost(400)) {
            var cursor = global
            var pickedRow: CatalogRow? = null
            var localIndex = 0
            for ((row, c) in counts) {
                if (cursor < c) { pickedRow = row; localIndex = cursor; break }
                cursor -= c
            }
            val row = pickedRow ?: counts.last().first
            val ref = runCatching { refAt(row, localIndex) }.getOrNull()
                ?: runCatching { refById(row, localIndex + 1) }.getOrNull()
            if (ref != null) {
                val key = "${row.pack.folderName}#${ref.id}"
                val blocked = (prevKey != null && total > 1 && key == prevKey) || (key in avoid)
                if (blocked) {
                    global = (global + 1 + positiveMod((seed / 7).hashMix(), (total - 1).coerceAtLeast(1))) % total
                } else {
                    return Qotd(row.pack.folderName, ref.id, row.pack.title, total, ref.title.ifBlank { ref.stemPreview.ifBlank { "Question ${ref.id}" } })
                }
            } else {
                global = (global + 1) % total
            }
        }
        // Exhausted/no-unique fallback: allow seen, but still avoid previous day when possible.
        global = positiveMod(seed.hashMix(), total)
        repeat((total + 2).coerceAtMost(200)) {
            var cursor = global
            var pickedRow: CatalogRow? = null
            var localIndex = 0
            for ((row, c) in counts) {
                if (cursor < c) { pickedRow = row; localIndex = cursor; break }
                cursor -= c
            }
            val row = pickedRow ?: counts.last().first
            val ref = runCatching { refAt(row, localIndex) }.getOrNull()
                ?: runCatching { refById(row, localIndex + 1) }.getOrNull()
            if (ref != null) {
                val key = "${row.pack.folderName}#${ref.id}"
                if (prevKey != null && total > 1 && key == prevKey) {
                    global = (global + 1 + positiveMod((seed / 7).hashMix(), (total - 1).coerceAtLeast(1))) % total
                } else {
                    return Qotd(row.pack.folderName, ref.id, row.pack.title, total, ref.title.ifBlank { ref.stemPreview.ifBlank { "Question ${ref.id}" } })
                }
            } else {
                global = (global + 1) % total
            }
        }
        return null
    }

    fun selectedExamBankFolders(settings: AppSettings): Set<String> =
        settings.examBankFolders.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun selectedExamBanks(rows: List<CatalogRow>, settings: AppSettings): List<CatalogRow> {
        val selected = selectedExamBankFolders(settings)
        val qbanks = rows.filter { it.kind == PackKind.QBank }
        if (selected.isEmpty()) return qbanks
        val filtered = qbanks.filter { it.pack.folderName in selected }
        return filtered.ifEmpty { qbanks }
    }

    private fun Long.hashMix(): Int {
        var x = this
        x = x xor (x ushr 33)
        x *= -0xae502812aa7333L
        x = x xor (x ushr 33)
        x *= -0x3b314601e57a13adL
        x = x xor (x ushr 33)
        return (x xor (x ushr 32)).toInt()
    }

    private fun positiveMod(v: Int, mod: Int): Int {
        if (mod <= 0) return 0
        val m = v % mod
        return if (m < 0) m + mod else m
    }

    fun isQotdAnswered(settings: AppSettings, epochDay: Long = todayEpochDay()): Boolean =
        settings.qotdLastAnsweredEpochDay == epochDay && settings.qotdQuestionId > 0

    /** Streak as of [epochDay], counting a break when the last answer was before yesterday. */
    fun effectiveStreak(settings: AppSettings, epochDay: Long = todayEpochDay()): Int {
        val last = settings.qotdLastAnsweredEpochDay
        val streak = settings.qotdStreak.coerceAtLeast(0)
        if (streak <= 0 || last < 0) return 0
        return if (last == epochDay || last == epochDay - 1) streak else 0
    }

    /** Streak computed from answered-day history (DB-first). Counts consecutive answered days ending today or yesterday. */
    fun streakFromHistory(answeredDays: Set<Long>, epochDay: Long = todayEpochDay()): Int {
        var d = when {
            answeredDays.contains(epochDay) -> epochDay
            answeredDays.contains(epochDay - 1) -> epochDay - 1
            else -> return 0
        }
        var count = 0
        while (answeredDays.contains(d)) {
            count++
            d--
            if (count > 4000) break // safety bound
        }
        return count
    }

    fun qotdStreakAfterAnswer(settings: AppSettings, epochDay: Long = todayEpochDay(), correct: Boolean): Int {
        val prevDay = settings.qotdLastAnsweredEpochDay
        val prevStreak = settings.qotdStreak.coerceAtLeast(0)
        val base = when {
            prevDay == epochDay -> prevStreak // already answered today; keep
            prevDay == epochDay - 1 -> prevStreak
            else -> 0
        }
        // Streak counts consecutive days you showed up (answered). Correctness is shown separately.
        return (if (prevDay == epochDay) base else base + 1).coerceAtLeast(1)
    }

    data class QotdDay(val epochDay: Long, val correct: Boolean, val streak: Int, val known: Boolean = true)

    fun qotdHistory(settings: AppSettings): Map<Long, QotdDay> {
        return runCatching {
            val obj = org.json.JSONObject(settings.qotdHistoryJson.ifBlank { "{}" })
            val out = linkedMapOf<Long, QotdDay>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val day = k.toLongOrNull() ?: continue
                val v = obj.optJSONObject(k) ?: continue
                val known = v.has("c")
                out[day] = QotdDay(day, v.optBoolean("c", false), v.optInt("s", 0).coerceAtLeast(0), known)
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun upsertQotdHistory(settings: AppSettings, day: Long, correct: Boolean, streak: Int): String {
        val obj = runCatching { org.json.JSONObject(settings.qotdHistoryJson.ifBlank { "{}" }) }.getOrDefault(org.json.JSONObject())
        val entry = org.json.JSONObject().put("c", correct).put("s", streak.coerceAtLeast(0))
        obj.put(day.toString(), entry)
        // keep last 120 days max to bound size
        val keys = obj.keys().asSequence().mapNotNull { it.toLongOrNull() }.sorted().toList()
        val drop = (keys.size - 120).coerceAtLeast(0)
        keys.take(drop).forEach { obj.remove(it.toString()) }
        return obj.toString()
    }

    /**
     * Repairs missing history entries implied by the stored streak/last-answered day.
     * Older app versions tracked streak but not per-day history; this backfills those
     * days as "attempted" (correctness unknown) so calendar/stats match the streak.
     */
    fun repairQotdHistory(settings: AppSettings, epochDay: Long = todayEpochDay()): String? {
        val last = settings.qotdLastAnsweredEpochDay
        val streak = settings.qotdStreak.coerceAtLeast(0)
        if (last < 0 || streak <= 0) return null
        // Only backfill when the stored streak is still current (ends today or yesterday).
        if (last != epochDay && last != epochDay - 1) return null
        val obj = runCatching { org.json.JSONObject(settings.qotdHistoryJson.ifBlank { "{}" }) }.getOrDefault(org.json.JSONObject())
        var changed = false
        // Ensure the last answered day exists (we know its correctness).
        val lastKey = last.toString()
        if (!obj.has(lastKey)) {
            obj.put(lastKey, org.json.JSONObject().put("c", settings.qotdLastCorrect).put("s", streak))
            changed = true
        }
        // Backfill previous consecutive streak days as attempted (correctness unknown).
        for (i in 1 until streak.coerceAtMost(120)) {
            val day = last - i
            val key = day.toString()
            if (obj.has(key)) continue
            val entry = org.json.JSONObject().put("s", (streak - i).coerceAtLeast(1))
            // no "c" key => known=false
            obj.put(key, entry)
            changed = true
        }
        if (!changed) return null
        val keys = obj.keys().asSequence().mapNotNull { it.toLongOrNull() }.sorted().toList()
        val drop = (keys.size - 120).coerceAtLeast(0)
        keys.take(drop).forEach { obj.remove(it.toString()) }
        return obj.toString()
    }

    data class ExamPlan(
        val name: String,
        val targetEpochDay: Long,
        val targetQuestions: Int,
        val daysLeft: Int,
        val answered: Int,
        val remaining: Int,
        val pacePerDay: Int,
    )

    fun examPlan(settings: AppSettings, answeredTotal: Int, epochDay: Long = todayEpochDay()): ExamPlan? {
        val targetDay = settings.examDateEpochDay
        if (targetDay <= 0L) return null
        val today = runCatching { LocalDate.ofEpochDay(epochDay) }.getOrNull() ?: return null
        val targetDate = runCatching { LocalDate.ofEpochDay(targetDay) }.getOrNull() ?: return null
        val daysLeft = ChronoUnit.DAYS.between(today, targetDate).toInt()
        val target = settings.examQuestionsTarget.coerceAtLeast(0)
        val remaining = (target - answeredTotal).coerceAtLeast(0)
        val pace = when {
            remaining == 0 -> 0
            daysLeft > 0 -> ceil(remaining.toDouble() / daysLeft.toDouble()).toInt()
            else -> remaining // overdue/today: everything remaining
        }
        return ExamPlan(
            name = settings.examName.trim().ifEmpty { "Exam" },
            targetEpochDay = targetDay,
            targetQuestions = target,
            daysLeft = daysLeft,
            answered = answeredTotal,
            remaining = remaining,
            pacePerDay = max(0, pace),
        )
    }

    fun examDateLabel(epochDay: Long): String {
        val d = runCatching { LocalDate.ofEpochDay(epochDay) }.getOrNull() ?: return ""
        return "${d.month.name.lowercase().replaceFirstChar { it.titlecase() }.take(3)} ${d.dayOfMonth}, ${d.year}"
    }

    fun countdownLabel(daysLeft: Int): String = when {
        daysLeft > 1 -> "$daysLeft days left"
        daysLeft == 1 -> "1 day left"
        daysLeft == 0 -> "Today"
        daysLeft == -1 -> "1 day ago"
        else -> "${abs(daysLeft)} days ago"
    }
}
