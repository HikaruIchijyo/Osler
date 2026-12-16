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
    fun questionOfDay(
        rows: List<CatalogRow>,
        questionsByFolder: (String) -> List<PackQuestion>,
        settings: AppSettings,
        epochDay: Long = todayEpochDay(),
    ): Qotd? {
        val qbanks = rows.filter { it.kind == PackKind.QBank && it.enabled && it.total > 0 }
        if (qbanks.isEmpty()) return null
        val candidates = ArrayList<Qotd>(1024)
        for (row in qbanks) {
            val qs = runCatching { questionsByFolder(row.pack.folderName) }.getOrDefault(emptyList())
            for (q in qs) {
                if (q.id <= 0 || q.stem.isBlank()) continue
                candidates += Qotd(row.pack.folderName, q.id, row.pack.title, 0, q.title.ifBlank { q.stem })
            }
        }
        if (candidates.isEmpty()) return null
        val sorted = candidates.sortedWith(compareBy({ it.folder }, { it.questionId }))

        // Same-day selection must stay stable (including after it is saved/clicked).
        if (settings.qotdDateEpochDay == epochDay && settings.qotdQuestionId > 0 && settings.qotdPack.isNotBlank()) {
            val saved = sorted.firstOrNull { it.folder == settings.qotdPack && it.questionId == settings.qotdQuestionId }
            if (saved != null) return saved.copy(totalCandidates = sorted.size)
        }

        val prevKey = if (settings.qotdDateEpochDay == epochDay - 1 && settings.qotdQuestionId > 0 && settings.qotdPack.isNotBlank()) {
            "${settings.qotdPack}#${settings.qotdQuestionId}"
        } else {
            null
        }
        val seed = epochDay
        var idx = positiveMod(seed.hashMix(), sorted.size)
        if (prevKey != null && sorted.size > 1 && "${sorted[idx].folder}#${sorted[idx].questionId}" == prevKey) {
            idx = (idx + 1 + positiveMod((seed / 7).hashMix(), sorted.size - 1)) % sorted.size
        }
        val picked = sorted[idx]
        return picked.copy(totalCandidates = sorted.size)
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
