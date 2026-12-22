package com.osler.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.min

data class DiagnosisOption(
    val diagnosisId: String,
    val name: String,
    val nameNorm: String,
    val aliases: List<String>,
)

data class DoctordleCase(
    val caseId: String,
    val source: String,
    val diagnosisId: String,
    val diagnosis: String,
    val clue: String,
    val difficulty: String,
    val tags: List<String>,
)

/**
 * Offline Doctordle content bundled as a read-only SQLite asset.
 * The DB is copied to app files on first use so SQLite can open it normally.
 */
class DoctordleRepository(private val context: Context) {

    private fun dbFile(): File {
        val out = File(context.filesDir, "doctordle/doctordle.db")
        if (out.exists() && out.length() > 0L) return out
        out.parentFile?.mkdirs()
        context.assets.open(ASSET_PATH).use { input ->
            FileOutputStream(out).use { output -> input.copyTo(output) }
        }
        return out
    }

    private fun open(): SQLiteDatabase =
        SQLiteDatabase.openDatabase(dbFile().path, null, SQLiteDatabase.OPEN_READONLY)

    private inline fun <T> withDb(block: (SQLiteDatabase) -> T): T {
        val db = open()
        return try {
            block(db)
        } finally {
            runCatching { db.close() }
        }
    }

    fun diagnosisCount(): Int = withDb { db ->
        db.rawQuery("SELECT COUNT(*) FROM diagnoses", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun caseCount(): Int = withDb { db ->
        db.rawQuery("SELECT COUNT(*) FROM cases", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun allDiagnoses(): List<DiagnosisOption> = withDb { db ->
        db.rawQuery("SELECT diagnosisId,name,nameNorm,aliases FROM diagnoses ORDER BY name COLLATE NOCASE", null).use { c ->
            val out = ArrayList<DiagnosisOption>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                out += DiagnosisOption(
                    diagnosisId = c.getString(0),
                    name = c.getString(1),
                    nameNorm = c.getString(2).orEmpty(),
                    aliases = decodeJsonList(c.getString(3)),
                )
            }
            out
        }
    }

    fun randomCase(excludeCaseIds: Set<String> = emptySet()): DoctordleCase? = withDb { db ->
        val cases = db.rawQuery(
            "SELECT caseId,source,diagnosisId,diagnosis,clue,difficulty,tags FROM cases ORDER BY caseId",
            null,
        ).use { c ->
            val out = ArrayList<DoctordleCase>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                out += DoctordleCase(
                    caseId = c.getString(0),
                    source = c.getString(1),
                    diagnosisId = c.getString(2),
                    diagnosis = c.getString(3),
                    clue = c.getString(4),
                    difficulty = c.getString(5).orEmpty(),
                    tags = decodeJsonList(c.getString(6)),
                )
            }
            out
        }
        val pool = cases.filter { it.caseId !in excludeCaseIds }
        val pickFrom = if (pool.isNotEmpty()) pool else cases
        pickFrom.randomOrNull()
    }

    fun caseById(caseId: String): DoctordleCase? = withDb { db ->
        db.rawQuery(
            "SELECT caseId,source,diagnosisId,diagnosis,clue,difficulty,tags FROM cases WHERE caseId=? LIMIT 1",
            arrayOf(caseId),
        ).use { c ->
            if (!c.moveToFirst()) return@withDb null
            DoctordleCase(
                caseId = c.getString(0),
                source = c.getString(1),
                diagnosisId = c.getString(2),
                diagnosis = c.getString(3),
                clue = c.getString(4),
                difficulty = c.getString(5).orEmpty(),
                tags = decodeJsonList(c.getString(6)),
            )
        }
    }

    companion object {
        const val ASSET_PATH = "doctordle/doctordle.db"

        fun normalize(s: String): String = s.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

        /** Rank diagnosis options for a typed query. Used for live suggestions while typing. */
        fun suggestions(query: String, options: List<DiagnosisOption>, limit: Int = 8): List<DiagnosisOption> {
            val q = normalize(query)
            if (q.isEmpty()) return emptyList()
            val tokens = q.split(' ').filter { it.isNotBlank() }
            return options.mapNotNull { opt ->
                val score = scoreOption(q, tokens, opt)
                if (score <= 0) null else opt to score
            }.sortedWith(compareByDescending<Pair<DiagnosisOption, Int>> { it.second }.thenBy { it.first.name.lowercase(Locale.ROOT) })
                .take(limit)
                .map { it.first }
        }

        private fun scoreOption(q: String, tokens: List<String>, opt: DiagnosisOption): Int {
            val name = opt.nameNorm.ifBlank { normalize(opt.name) }
            if (name.isEmpty()) return 0
            var score = 0
            if (name == q) score += 1200
            if (name.startsWith(q)) score += 700
            if (name.contains(q)) score += 400
            // token coverage
            var matched = 0
            for (t in tokens) {
                if (name.startsWith(t)) { score += 120; matched++ }
                else if (name.contains(" $t")) { score += 90; matched++ }
                else if (name.contains(t)) { score += 60; matched++ }
            }
            if (matched == tokens.size && tokens.isNotEmpty()) score += 250
            // alias matches (lower weight than primary name)
            for (alias in opt.aliases) {
                val a = normalize(alias)
                if (a.isEmpty()) continue
                if (a == q) score += 900
                else if (a.startsWith(q)) score += 500
                else if (a.contains(q)) score += 260
                for (t in tokens) {
                    if (a.contains(t)) score += 30
                }
            }
            // small penalty for very long names when query is short (keeps tight matches on top)
            if (q.length <= 4) score -= min(40, (name.length - q.length).coerceAtLeast(0) / 6)
            return score
        }

        fun isCorrectGuess(guess: DiagnosisOption, case: DoctordleCase): Boolean =
            guess.diagnosisId == case.diagnosisId || normalize(guess.name) == normalize(case.diagnosis)

        private fun decodeJsonList(raw: String?): List<String> {
            if (raw.isNullOrBlank() || raw == "[]") return emptyList()
            return runCatching {
                val arr = org.json.JSONArray(raw)
                List(arr.length()) { i -> arr.optString(i).orEmpty() }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        }
    }
}
