package com.osler.app.data

import com.osler.app.ui.theme.AppSettings
import java.time.LocalDate
import kotlin.math.max

/**
 * Deterministic one-case-per-day Doctordle drill, mirroring QOTD's local day and streak model.
 * A case is never repeated until every bundled case has appeared once; after that the daily
 * selection stays deterministic and still avoids the immediately previous day's case.
 */
object DoctordleDaily {

    const val MAX_GUESSES = 6

    data class DayRecord(
        val epochDay: Long,
        val correct: Boolean,
        val streak: Int,
        val caseId: String = "",
        val known: Boolean = true,
    )

    data class Guess(val id: String, val name: String, val correct: Boolean)

    fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

    /** Picks the single case for [epochDay], keeping today's saved selection stable. */
    fun caseForDay(
        repo: DoctordleRepository,
        settings: AppSettings,
        epochDay: Long = todayEpochDay(),
        history: Map<Long, DayRecord> = history(settings),
    ): DoctordleCase? {
        if (settings.doctordleDateEpochDay == epochDay && settings.doctordleCaseId.isNotBlank()) {
            val saved = runCatching { repo.caseById(settings.doctordleCaseId) }.getOrNull()
            if (saved != null) return saved
        }
        val ids = repo.allCaseIds()
        if (ids.isEmpty()) return null

        // Only previous days consume the pool, so today's case is fixed once chosen.
        val used = history.filter { it.key < epochDay }.mapNotNull { it.value.caseId.takeIf { id -> id.isNotBlank() } }.toSet()
        val previousCaseId = history[epochDay - 1]?.caseId.orEmpty()
        var pool = ids.filter { it !in used }
        if (pool.isEmpty()) {
            // Pool exhausted: allow repeats but avoid yesterday's case when possible.
            pool = if (ids.size > 1) ids.filter { it != previousCaseId } else ids
        }
        val pick = pool[positiveMod(epochDay.hashMix(), pool.size)]
        return repo.caseById(pick)
    }

    fun isAnsweredToday(settings: AppSettings, epochDay: Long = todayEpochDay()): Boolean =
        settings.doctordleLastAnsweredEpochDay == epochDay && settings.doctordleCaseId.isNotBlank()

    /** Consecutive answered days ending today or yesterday; a missed day resets to 0. */
    fun effectiveStreak(settings: AppSettings, epochDay: Long = todayEpochDay()): Int {
        val last = settings.doctordleLastAnsweredEpochDay
        val streak = settings.doctordleStreak.coerceAtLeast(0)
        if (streak <= 0 || last < 0) return 0
        return if (last == epochDay || last == epochDay - 1) streak else 0
    }

    fun streakAfterAnswer(settings: AppSettings, epochDay: Long = todayEpochDay()): Int {
        val prevDay = settings.doctordleLastAnsweredEpochDay
        val prevStreak = settings.doctordleStreak.coerceAtLeast(0)
        val base = if (prevDay == epochDay - 1) prevStreak else 0
        return (if (prevDay == epochDay) max(prevStreak, 1) else base + 1).coerceAtLeast(1)
    }

    fun history(settings: AppSettings): Map<Long, DayRecord> = runCatching {
        val obj = org.json.JSONObject(settings.doctordleHistoryJson.ifBlank { "{}" })
        val out = linkedMapOf<Long, DayRecord>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val day = k.toLongOrNull() ?: continue
            val v = obj.optJSONObject(k) ?: continue
            out[day] = DayRecord(
                epochDay = day,
                correct = v.optBoolean("c", false),
                streak = v.optInt("s", 0).coerceAtLeast(0),
                caseId = v.optString("id").orEmpty(),
                known = v.has("c"),
            )
        }
        out
    }.getOrDefault(emptyMap())

    fun upsertHistory(
        settings: AppSettings,
        day: Long,
        correct: Boolean,
        streak: Int,
        caseId: String,
    ): String {
        val obj = runCatching { org.json.JSONObject(settings.doctordleHistoryJson.ifBlank { "{}" }) }
            .getOrDefault(org.json.JSONObject())
        val entry = org.json.JSONObject()
            .put("c", correct)
            .put("s", streak.coerceAtLeast(0))
            .put("id", caseId.take(200))
        obj.put(day.toString(), entry)
        val keys = obj.keys().asSequence().mapNotNull { it.toLongOrNull() }.sorted().toList()
        // Keep enough days to cover the whole bundled case pool without repeats.
        keys.take((keys.size - 2000).coerceAtLeast(0)).forEach { obj.remove(it.toString()) }
        return obj.toString()
    }

    fun parseGuesses(json: String): List<Guess> = runCatching {
        val arr = org.json.JSONArray(json.ifBlank { "[]" })
        (0 until minOf(arr.length(), MAX_GUESSES)).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").orEmpty()
            val name = o.optString("name").orEmpty()
            if (id.isBlank() && name.isBlank()) null else Guess(id, name, o.optBoolean("correct", false))
        }
    }.getOrDefault(emptyList())

    fun serializeGuesses(guesses: List<Guess>): String {
        val arr = org.json.JSONArray()
        guesses.take(MAX_GUESSES).forEach { g ->
            arr.put(org.json.JSONObject().put("id", g.id.take(200)).put("name", g.name.take(300)).put("correct", g.correct))
        }
        return arr.toString()
    }

    fun parseSeenIds(json: String): Set<String> = runCatching {
        val arr = org.json.JSONArray(json.ifBlank { "[]" })
        (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }.toSet()
    }.getOrDefault(emptySet())

    fun serializeSeenIds(ids: Collection<String>): String {
        val arr = org.json.JSONArray()
        ids.forEach { id -> if (id.isNotBlank()) arr.put(id.take(200)) }
        return arr.toString()
    }

    /**
     * Picks a random practice case not in [seenIds]. Returns null when the pool is exhausted
     * (caller should offer an explicit reset). [excludeCaseId] avoids repeating the current case.
     */
    fun pickPracticeCase(
        repo: DoctordleRepository,
        seenIds: Set<String>,
        excludeCaseId: String = "",
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): DoctordleCase? {
        val ids = repo.allCaseIds()
        if (ids.isEmpty()) return null
        var pool = ids.filter { it !in seenIds }
        if (pool.isEmpty()) return null
        if (pool.size > 1 && excludeCaseId.isNotBlank()) {
            val withoutCurrent = pool.filter { it != excludeCaseId }
            if (withoutCurrent.isNotEmpty()) pool = withoutCurrent
        }
        val pick = pool[random.nextInt(pool.size)]
        return repo.caseById(pick)
    }

    fun practicePoolExhausted(repo: DoctordleRepository, seenIds: Set<String>): Boolean {
        val ids = repo.allCaseIds()
        return ids.isNotEmpty() && ids.all { it in seenIds }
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
}
