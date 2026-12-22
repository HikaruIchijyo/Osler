package com.osler.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

/**
 * Versioned local app DB for structured domain data (QOTD history, Doctordle runs, achievements,
 * search/index state). Additive, migration-safe: unknown future columns are tolerated by readers,
 * unknown DB versions are never downgraded. Large blobs stay as files; keys stay in Keystore.
 */
class OslerDb(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    dbPath(context.applicationContext).absolutePath,
    null,
    VERSION,
) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS doctordle_runs(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                day_epoch INTEGER NOT NULL,
                case_id TEXT NOT NULL,
                mode TEXT NOT NULL,
                solved INTEGER NOT NULL,
                guesses INTEGER NOT NULL,
                answered_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_doctordle_runs_day ON doctordle_runs(day_epoch)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_doctordle_runs_case ON doctordle_runs(case_id)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS qotd_history(
                day_epoch INTEGER PRIMARY KEY,
                pack TEXT NOT NULL DEFAULT '',
                question_id INTEGER NOT NULL DEFAULT -1,
                answer_index INTEGER NOT NULL DEFAULT -1,
                correct INTEGER NOT NULL DEFAULT 0,
                score INTEGER NOT NULL DEFAULT 0,
                completed INTEGER NOT NULL DEFAULT 0,
                answered_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS achievements(
                id TEXT PRIMARY KEY,
                unlocked_at INTEGER NOT NULL,
                seen INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS meta(
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive migrations only; never drop user data.
        var v = oldVersion
        if (v < 2) {
            // reserved for future migration
            v = 2
        }
        if (v < 3) {
            v = 3
        }
        // v==newVersion: nothing to do yet (v1 schema created above)
    }

    fun recordDoctordleRun(dayEpoch: Long, caseId: String, mode: String, solved: Boolean, guesses: Int, answeredAt: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.insert("doctordle_runs", null, ContentValues().apply {
            put("day_epoch", dayEpoch)
            put("case_id", caseId)
            put("mode", mode)
            put("solved", if (solved) 1 else 0)
            put("guesses", guesses.coerceAtLeast(0))
            put("answered_at", answeredAt)
        })
    }

    fun doctordleStats(): DoctordleStats {
        val db = readableDatabase
        fun count(sql: String, args: Array<String> = emptyArray()): Int =
            db.rawQuery(sql, args).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        val total = count("SELECT COUNT(*) FROM doctordle_runs")
        val solved = count("SELECT COUNT(*) FROM doctordle_runs WHERE solved=1")
        val dailySolved = count("SELECT COUNT(*) FROM doctordle_runs WHERE solved=1 AND mode='daily'")
        val practiceSolved = count("SELECT COUNT(*) FROM doctordle_runs WHERE solved=1 AND mode='practice'")
        val dist = IntArray(7) // index = guesses (1..6)
        db.rawQuery("SELECT guesses, COUNT(*) FROM doctordle_runs WHERE solved=1 AND guesses BETWEEN 1 AND 6 GROUP BY guesses", null).use { c ->
            while (c.moveToNext()) {
                val g = c.getInt(0)
                if (g in 1..6) dist[g] = c.getInt(1)
            }
        }
        return DoctordleStats(total = total, solved = solved, dailySolved = dailySolved, practiceSolved = practiceSolved, guessDistribution = dist.toList())
    }

    data class DoctordleStats(
        val total: Int,
        val solved: Int,
        val dailySolved: Int,
        val practiceSolved: Int,
        val guessDistribution: List<Int>, // index 0 unused, 1..6
    )

    companion object {
        private const val VERSION = 1
        private fun dbPath(context: Context): File = File(context.filesDir, "osler.db")
    }
}
