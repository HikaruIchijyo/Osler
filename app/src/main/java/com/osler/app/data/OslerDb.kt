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
        runCatching { db.enableWriteAheadLogging() }
        runCatching { db.execSQL("PRAGMA synchronous=NORMAL") }
        runCatching { db.execSQL("PRAGMA temp_store=MEMORY") }
        runCatching { db.execSQL("PRAGMA busy_timeout=5000") }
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
            CREATE TABLE IF NOT EXISTS achievement_progress(
                id TEXT PRIMARY KEY,
                value INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS index_state(
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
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
        createModuleSearchTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive migrations only; never drop user data.
        var v = oldVersion
        if (v < 2) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS achievement_progress(
                id TEXT PRIMARY KEY,
                value INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )""".trimIndent())
            db.execSQL("""CREATE TABLE IF NOT EXISTS index_state(
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )""".trimIndent())
            v = 2
        }
        if (v < 3) {
            createModuleSearchTables(db)
            v = 3
        }
        if (v < 4) {
            createModuleSearchFts(db)
            rebuildModuleSearchFts(db)
            v = 4
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Never crash on downgrade; keep existing data. Future app versions may re-upgrade.
        AppLog.w("OslerDb", "DB downgrade requested", "old=$oldVersion new=$newVersion")
    }

    private fun createModuleSearchTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS module_search(
                pack_folder TEXT NOT NULL,
                kind TEXT NOT NULL,
                item_id INTEGER NOT NULL,
                title TEXT NOT NULL DEFAULT '',
                body TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '',
                specialty TEXT NOT NULL DEFAULT '',
                norm TEXT NOT NULL DEFAULT '',
                PRIMARY KEY(pack_folder, kind, item_id)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_module_search_pack ON module_search(pack_folder)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_module_search_kind ON module_search(kind)")
        createModuleSearchFts(db)
        // Token index state is stored in index_state (keyed by pack folder / global).
    }

    private fun createModuleSearchFts(db: SQLiteDatabase) {
        runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS module_search_fts USING fts5(
                    pack_folder UNINDEXED,
                    kind UNINDEXED,
                    item_id UNINDEXED,
                    title,
                    body,
                    tags,
                    specialty,
                    norm,
                    tokenize='unicode61 remove_diacritics 2'
                )
                """.trimIndent()
            )
        }
    }

    /** One-time migration: populate FTS from existing module_search rows (no pack re-read). */
    private fun rebuildModuleSearchFts(db: SQLiteDatabase) {
        runCatching {
            val hasRows = db.rawQuery("SELECT COUNT(*) FROM module_search", null).use { c -> c.moveToFirst() && c.getInt(0) > 0 }
            if (!hasRows) return
            db.execSQL("DELETE FROM module_search_fts")
            db.execSQL(
                """
                INSERT INTO module_search_fts(pack_folder,kind,item_id,title,body,tags,specialty,norm)
                SELECT pack_folder,kind,item_id,title,body,tags,specialty,norm FROM module_search
                """.trimIndent()
            )
        }.onFailure { AppLog.w("OslerDb", "FTS rebuild failed (will reindex lazily)", it.message.orEmpty()) }
    }

    private fun hasFtsTable(db: SQLiteDatabase = readableDatabase): Boolean = runCatching {
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='module_search_fts' LIMIT 1", null).use { it.moveToFirst() }
    }.getOrDefault(false)

        private fun ftsMatchQuery(tokens: List<String>): String {
        // Prefix tokens for instant-feel search; quote each token to avoid FTS syntax errors.
        return tokens.mapNotNull { t ->
            val clean = t.replace("\"", "").replace("'", "").trim()
            if (clean.length < 2) null else "\"$clean\"*"
        }.joinToString(" AND ")
    }

    fun recordDoctordleRun(dayEpoch: Long, caseId: String, mode: String, solved: Boolean, guesses: Int, answeredAt: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        val cleanMode = mode.take(32).ifBlank { "daily" }
        db.beginTransaction()
        try {
            // One daily run per local day: history/streak/no-repeat selection are keyed by day.
            if (cleanMode == "daily") {
                db.delete("doctordle_runs", "mode='daily' AND day_epoch=?", arrayOf(dayEpoch.toString()))
            }
            db.insert("doctordle_runs", null, ContentValues().apply {
                put("day_epoch", dayEpoch)
                put("case_id", caseId)
                put("mode", cleanMode)
                put("solved", if (solved) 1 else 0)
                put("guesses", guesses.coerceAtLeast(0))
                put("answered_at", answeredAt)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    data class DoctordleDay(val solved: Boolean, val caseId: String, val guesses: Int)

    /** Full daily case history, used for no-repeat selection and the monthly report. */
    fun doctordleDailyDays(): Map<Long, DoctordleDay> {
        val db = readableDatabase
        return db.rawQuery("SELECT day_epoch, solved, case_id, guesses FROM doctordle_runs WHERE mode='daily' ORDER BY day_epoch ASC", null).use { c ->
            val out = linkedMapOf<Long, DoctordleDay>()
            while (c.moveToNext()) {
                out[c.getLong(0)] = DoctordleDay(c.getInt(1) == 1, c.getString(2).orEmpty(), c.getInt(3))
            }
            out
        }
    }

    fun doctordleDailyHistory(): Map<Long, Boolean> = doctordleDailyDays().mapValues { it.value.solved }

    /** Daily run for [dayEpoch], or null if that day has not been answered. */
    fun doctordleToday(dayEpoch: Long): DoctordleDay? =
        doctordleDailyDays()[dayEpoch]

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

    fun recordQotd(dayEpoch: Long, pack: String, questionId: Int, answerIndex: Int, correct: Boolean, completed: Boolean = true, answeredAt: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.insertWithOnConflict("qotd_history", null, ContentValues().apply {
            put("day_epoch", dayEpoch)
            put("pack", pack)
            put("question_id", questionId)
            put("answer_index", answerIndex)
            put("correct", if (correct) 1 else 0)
            put("score", if (correct) 1 else 0)
            put("completed", if (completed) 1 else 0)
            put("answered_at", answeredAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun seenQotdKeys(resetAfterEpochDay: Long = -1L): Set<String> {
        val db = readableDatabase
        val sql = if (resetAfterEpochDay >= 0)
            "SELECT pack, question_id FROM qotd_history WHERE completed=1 AND day_epoch > ?"
        else
            "SELECT pack, question_id FROM qotd_history WHERE completed=1"
        val args = if (resetAfterEpochDay >= 0) arrayOf(resetAfterEpochDay.toString()) else emptyArray()
        return db.rawQuery(sql, args).use { c ->
            val out = linkedSetOf<String>()
            while (c.moveToNext()) {
                val pack = c.getString(0).orEmpty()
                val qid = c.getInt(1)
                if (pack.isNotBlank() && qid > 0) out += "$pack#$qid"
            }
            out
        }
    }

    /** QOTD history from DB as dayEpoch -> correct. */
    fun qotdHistoryDays(): Map<Long, Boolean> {
        val db = readableDatabase
        return db.rawQuery("SELECT day_epoch, correct FROM qotd_history WHERE completed=1 ORDER BY day_epoch ASC", null).use { c ->
            val out = linkedMapOf<Long, Boolean>()
            while (c.moveToNext()) out[c.getLong(0)] = c.getInt(1) == 1
            out
        }
    }

    /** Latest completed QOTD row (day, correct) or null. */
    fun latestQotd(): Pair<Long, Boolean>? {
        val db = readableDatabase
        return db.rawQuery("SELECT day_epoch, correct FROM qotd_history WHERE completed=1 ORDER BY day_epoch DESC LIMIT 1", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) to (c.getInt(1) == 1) else null
        }
    }

    data class QotdRecord(val dayEpoch: Long, val pack: String, val questionId: Int, val answerIndex: Int, val correct: Boolean)

    fun qotdRecord(dayEpoch: Long): QotdRecord? {
        val db = readableDatabase
        return db.rawQuery(
            "SELECT day_epoch, pack, question_id, answer_index, correct FROM qotd_history WHERE completed=1 AND day_epoch=? LIMIT 1",
            arrayOf(dayEpoch.toString()),
        ).use { c ->
            if (c.moveToFirst()) QotdRecord(c.getLong(0), c.getString(1).orEmpty(), c.getInt(2), c.getInt(3), c.getInt(4) == 1) else null
        }
    }

    /** Consecutive answered-day streak ending today or yesterday, computed from DB history. */
    fun qotdStreak(todayEpochDay: Long): Int = StudyInsights.streakFromHistory(qotdHistoryDays().keys, todayEpochDay)

    /** Consecutive answered-day streak ending today or yesterday, computed from daily runs. */
    fun doctordleStreak(todayEpochDay: Long): Int = StudyInsights.streakFromHistory(doctordleDailyDays().keys, todayEpochDay)

    /** Latest daily Doctordle run (day, solved) or null. */
    fun latestDoctordleDaily(): Pair<Long, Boolean>? {
        val db = readableDatabase
        return db.rawQuery("SELECT day_epoch, solved FROM doctordle_runs WHERE mode='daily' ORDER BY day_epoch DESC LIMIT 1", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) to (c.getInt(1) == 1) else null
        }
    }

    /** One-time import from legacy SettingsStore Doctordle JSON history. */
    fun importLegacyDoctordleHistory(json: String) {
        if (json.isBlank() || json == "{}" || json.length > 500_000) return
        val db = writableDatabase
        val existing = db.rawQuery("SELECT COUNT(*) FROM doctordle_runs WHERE mode='daily'", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        if (existing > 0) return
        val obj = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return
        val keys = obj.keys()
        db.beginTransaction()
        try {
            while (keys.hasNext()) {
                val k = keys.next()
                val day = k.toLongOrNull() ?: continue
                val v = obj.optJSONObject(k) ?: continue
                if (!v.has("c") && !v.has("s") && !v.has("id")) continue
                db.insert("doctordle_runs", null, ContentValues().apply {
                    put("day_epoch", day)
                    put("case_id", v.optString("id").take(200))
                    put("mode", "daily")
                    put("solved", if (v.optBoolean("c", false)) 1 else 0)
                    put("guesses", 0)
                    put("answered_at", 0L)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Imports both legacy QOTD and Doctordle settings histories when their DB tables are empty. */
    fun importLegacyHistories(qotdJson: String, doctordleJson: String) {
        importLegacyQotdHistory(qotdJson)
        importLegacyDoctordleHistory(doctordleJson)
    }

    /** One-time-ish import from legacy SettingsStore JSON history. */
    fun importLegacyQotdHistory(json: String) {
        if (json.isBlank() || json == "{}" || json.length > 200_000) return
        val db = writableDatabase
        val existing = db.rawQuery("SELECT COUNT(*) FROM qotd_history", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        if (existing > 0) return
        val obj = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return
        val keys = obj.keys()
        db.beginTransaction()
        try {
            while (keys.hasNext()) {
                val k = keys.next()
                val day = k.toLongOrNull() ?: continue
                val v = obj.optJSONObject(k) ?: continue
                val known = v.has("c")
                val correct = v.optBoolean("c", false)
                val cv = ContentValues().apply {
                    put("day_epoch", day)
                    put("pack", "")
                    put("question_id", 0)
                    put("answer_index", -1)
                    put("correct", if (correct) 1 else 0)
                    put("score", if (correct) 1 else 0)
                    put("completed", 1)
                    put("answered_at", 0L)
                }
                if (known || v.has("s")) {
                    db.insertWithOnConflict("qotd_history", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun unlockAchievement(id: String, at: Long = System.currentTimeMillis()): Boolean {
        val db = writableDatabase
        val existing = db.rawQuery("SELECT 1 FROM achievements WHERE id=? LIMIT 1", arrayOf(id)).use { it.moveToFirst() }
        if (existing) return false
        db.insert("achievements", null, ContentValues().apply {
            put("id", id)
            put("unlocked_at", at)
            put("seen", 0)
        })
        return true
    }

    fun unlockedAchievements(): Set<String> {
        val db = readableDatabase
        return db.rawQuery("SELECT id FROM achievements", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0).orEmpty()) }
        }
    }

    data class DoctordleStats(
        val total: Int,
        val solved: Int,
        val dailySolved: Int,
        val practiceSolved: Int,
        val guessDistribution: List<Int>, // index 0 unused, 1..6
    )

    data class ModuleSearchRow(
        val packFolder: String,
        val kind: String, // question | library | drug
        val itemId: Int,
        val title: String,
        val body: String,
        val tags: String = "",
        val specialty: String = "",
    )

    data class ModuleSearchHit(
        val packFolder: String,
        val kind: String,
        val itemId: Int,
        val title: String,
        val snippet: String,
        val score: Int,
    )

    /** Replaces the indexed search rows for one pack atomically. */
    fun replaceModuleSearch(packFolder: String, rows: List<ModuleSearchRow>, marker: String = "") {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("module_search", "pack_folder=?", arrayOf(packFolder))
            runCatching { db.execSQL("DELETE FROM module_search_fts WHERE pack_folder = ?", arrayOf(packFolder)) }
            for (r in rows.take(12000)) {
                val norm = SearchText.normalize(listOf(r.title, r.body, r.tags, r.specialty).joinToString(" "))
                val cv = ContentValues().apply {
                    put("pack_folder", r.packFolder)
                    put("kind", r.kind)
                    put("item_id", r.itemId)
                    put("title", r.title.take(500))
                    put("body", r.body.take(1200))
                    put("tags", r.tags.take(300))
                    put("specialty", r.specialty.take(300))
                    put("norm", norm.take(4000))
                }
                db.insertWithOnConflict("module_search", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                runCatching { db.insert("module_search_fts", null, cv) }
            }
            if (marker.isNotBlank()) setIndexState("module_index::$packFolder", marker)
            setIndexState("module_index_rows::$packFolder", minOf(rows.size, 12000).toString())
            setIndexState("module_index_built_at", System.currentTimeMillis().toString())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun removeModuleSearch(packFolder: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("module_search", "pack_folder=?", arrayOf(packFolder))
            runCatching { db.execSQL("DELETE FROM module_search_fts WHERE pack_folder = ?", arrayOf(packFolder)) }
            db.delete("index_state", "key=?", arrayOf("module_index::$packFolder"))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun indexedPackMarker(packFolder: String): String? = getIndexState("module_index::$packFolder")

    fun setIndexState(key: String, value: String) {
        writableDatabase.insertWithOnConflict("index_state", null, ContentValues().apply {
            put("key", key); put("value", value)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getIndexState(key: String): String? {
        return readableDatabase.rawQuery("SELECT value FROM index_state WHERE key=? LIMIT 1", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun indexedPackCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(DISTINCT pack_folder) FROM module_search", null
    ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun indexedPackFolders(): List<String> = readableDatabase.rawQuery(
        "SELECT DISTINCT pack_folder FROM module_search", null
    ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0).orEmpty()) } }

    /**
     * Offline ranked search over indexed module content.
     * Fast path: FTS5 MATCH candidate retrieval. Fallback: legacy LIKE scan.
     * Ranking stays code-only (field weights + specialty/tag prior).
     */
    fun searchModuleContent(query: String, limit: Int = 60, kinds: Set<String>? = null): List<ModuleSearchHit> {
        val q = SearchText.normalize(query).take(200)
        val tokens = SearchText.tokens(q)
        if (tokens.isEmpty()) return emptyList()
        val db = readableDatabase
        val fts = runCatching { searchModuleContentFts(db, q, tokens, limit, kinds) }.getOrNull()
        if (fts != null) return fts
        return searchModuleContentLike(db, q, tokens, limit, kinds)
    }

    private fun searchModuleContentFts(
        db: SQLiteDatabase,
        q: String,
        tokens: List<String>,
        limit: Int,
        kinds: Set<String>?,
    ): List<ModuleSearchHit>? {
        if (!hasFtsTable(db)) return null
        val match = ftsMatchQuery(tokens)
        if (match.isBlank()) return null
        val where = buildString {
            append("module_search_fts MATCH ?")
            if (!kinds.isNullOrEmpty()) {
                append(" AND kind IN (")
                append(kinds.joinToString(",") { "?" })
                append(")")
            }
        }
        val args = ArrayList<String>(1 + (kinds?.size ?: 0))
        args += match
        kinds?.forEach { args += it }
        val out = ArrayList<ModuleSearchHit>(limit)
        db.rawQuery(
            "SELECT pack_folder,kind,item_id,title,body,tags,specialty FROM module_search_fts WHERE $where ORDER BY bm25(module_search_fts) LIMIT 300",
            args.toTypedArray()
        ).use { c ->
            val scored = ArrayList<ModuleSearchHit>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                val pack = c.getString(0).orEmpty()
                val kind = c.getString(1).orEmpty()
                val itemId = c.getInt(2)
                val title = c.getString(3).orEmpty()
                val body = c.getString(4).orEmpty()
                val tags = c.getString(5).orEmpty()
                val specialty = c.getString(6).orEmpty()
                val titleN = SearchText.normalize(title)
                val tagsN = SearchText.normalize(tags)
                val specN = SearchText.normalize(specialty)
                val bodyN = SearchText.normalize(body)
                val score = SearchText.score(tokens, titleN, bodyN, tagsN, specN, q)
                if (score <= 0) continue
                val snippet = SearchText.snippet(body.ifBlank { title }, tokens)
                scored += ModuleSearchHit(pack, kind, itemId, title, snippet, score)
            }
            scored.sortWith(compareByDescending<ModuleSearchHit> { it.score }.thenBy { it.title.lowercase() })
            for (i in 0 until minOf(limit, scored.size)) out += scored[i]
        }
        // If FTS exists but is empty (pre-reindex), return null to allow LIKE fallback.
        return if (out.isEmpty()) {
            val ftsCount = runCatching {
                db.rawQuery("SELECT COUNT(*) FROM module_search_fts", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            }.getOrDefault(0)
            if (ftsCount == 0) null else out
        } else out
    }

    private fun searchModuleContentLike(
        db: SQLiteDatabase,
        q: String,
        tokens: List<String>,
        limit: Int,
        kinds: Set<String>?,
    ): List<ModuleSearchHit> {
        val where = buildString {
            append("(")
            append(tokens.joinToString(" AND ") { "norm LIKE ?" })
            append(")")
            if (!kinds.isNullOrEmpty()) {
                append(" AND kind IN (")
                append(kinds.joinToString(",") { "?" })
                append(")")
            }
        }
        val args = ArrayList<String>(tokens.size + (kinds?.size ?: 0))
        tokens.forEach { args += "%$it%" }
        kinds?.forEach { args += it }
        val out = ArrayList<ModuleSearchHit>(limit)
        db.rawQuery(
            "SELECT pack_folder,kind,item_id,title,body,tags,specialty FROM module_search WHERE $where LIMIT 400",
            args.toTypedArray()
        ).use { c ->
            val scored = ArrayList<ModuleSearchHit>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                val pack = c.getString(0).orEmpty()
                val kind = c.getString(1).orEmpty()
                val itemId = c.getInt(2)
                val title = c.getString(3).orEmpty()
                val body = c.getString(4).orEmpty()
                val tags = c.getString(5).orEmpty()
                val specialty = c.getString(6).orEmpty()
                val titleN = SearchText.normalize(title)
                val tagsN = SearchText.normalize(tags)
                val specN = SearchText.normalize(specialty)
                val bodyN = SearchText.normalize(body)
                val score = SearchText.score(tokens, titleN, bodyN, tagsN, specN, q)
                if (score <= 0) continue
                val snippet = SearchText.snippet(body.ifBlank { title }, tokens)
                scored += ModuleSearchHit(pack, kind, itemId, title, snippet, score)
            }
            scored.sortWith(compareByDescending<ModuleSearchHit> { it.score }.thenBy { it.title.lowercase() })
            for (i in 0 until minOf(limit, scored.size)) out += scored[i]
        }
        return out
    }

    fun exportAll(): org.json.JSONObject {
        val db = readableDatabase
        val root = org.json.JSONObject()
        val runs = org.json.JSONArray()
        db.rawQuery("SELECT day_epoch,case_id,mode,solved,guesses,answered_at FROM doctordle_runs ORDER BY answered_at ASC", null).use { c ->
            while (c.moveToNext()) {
                runs.put(org.json.JSONObject().apply {
                    put("day", c.getLong(0))
                    put("caseId", c.getString(1).orEmpty())
                    put("mode", c.getString(2).orEmpty())
                    put("solved", c.getInt(3) == 1)
                    put("guesses", c.getInt(4))
                    put("at", c.getLong(5))
                })
            }
        }
        root.put("doctordleRuns", runs)
        val qotd = org.json.JSONArray()
        db.rawQuery("SELECT day_epoch,pack,question_id,answer_index,correct,score,completed,answered_at FROM qotd_history ORDER BY day_epoch ASC", null).use { c ->
            while (c.moveToNext()) {
                qotd.put(org.json.JSONObject().apply {
                    put("day", c.getLong(0))
                    put("pack", c.getString(1).orEmpty())
                    put("qid", c.getInt(2))
                    put("answer", c.getInt(3))
                    put("correct", c.getInt(4) == 1)
                    put("score", c.getInt(5))
                    put("completed", c.getInt(6) == 1)
                    put("at", c.getLong(7))
                })
            }
        }
        root.put("qotdHistory", qotd)
        val ach = org.json.JSONArray()
        db.rawQuery("SELECT id,unlocked_at,seen FROM achievements ORDER BY unlocked_at ASC", null).use { c ->
            while (c.moveToNext()) {
                ach.put(org.json.JSONObject().apply {
                    put("id", c.getString(0).orEmpty())
                    put("at", c.getLong(1))
                    put("seen", c.getInt(2) == 1)
                })
            }
        }
        root.put("achievements", ach)
        val prog = org.json.JSONArray()
        db.rawQuery("SELECT id,value,updated_at FROM achievement_progress ORDER BY id ASC", null).use { c ->
            while (c.moveToNext()) {
                prog.put(org.json.JSONObject().apply {
                    put("id", c.getString(0).orEmpty()); put("value", c.getInt(1)); put("at", c.getLong(2))
                })
            }
        }
        root.put("achievementProgress", prog)
        val idx = org.json.JSONArray()
        db.rawQuery("SELECT key,value FROM index_state ORDER BY key ASC", null).use { c ->
            while (c.moveToNext()) {
                idx.put(org.json.JSONObject().apply { put("key", c.getString(0).orEmpty()); put("value", c.getString(1).orEmpty()) })
            }
        }
        root.put("indexState", idx)
        return root
    }

    fun restoreAll(root: org.json.JSONObject, replace: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (replace) {
                db.delete("doctordle_runs", null, null)
                db.delete("qotd_history", null, null)
                db.delete("achievements", null, null)
                db.delete("achievement_progress", null, null)
                db.delete("index_state", null, null)
            }
            val runs = root.optJSONArray("doctordleRuns")
            if (runs != null) {
                for (i in 0 until runs.length()) {
                    val o = runs.optJSONObject(i) ?: continue
                    val caseId = o.optString("caseId").take(200)
                    val mode = o.optString("mode").take(32).ifBlank { "daily" }
                    if (caseId.isBlank()) continue
                    db.insert("doctordle_runs", null, ContentValues().apply {
                        put("day_epoch", o.optLong("day"))
                        put("case_id", caseId)
                        put("mode", mode)
                        put("solved", if (o.optBoolean("solved")) 1 else 0)
                        put("guesses", o.optInt("guesses").coerceIn(0, 20))
                        put("answered_at", o.optLong("at"))
                    })
                }
            }
            val qotd = root.optJSONArray("qotdHistory")
            if (qotd != null) {
                for (i in 0 until qotd.length()) {
                    val o = qotd.optJSONObject(i) ?: continue
                    val day = o.optLong("day")
                    if (day <= 0L) continue
                    db.insertWithOnConflict("qotd_history", null, ContentValues().apply {
                        put("day_epoch", day)
                        put("pack", o.optString("pack").take(256))
                        put("question_id", o.optInt("qid", -1))
                        put("answer_index", o.optInt("answer", -1))
                        put("correct", if (o.optBoolean("correct")) 1 else 0)
                        put("score", o.optInt("score"))
                        put("completed", if (o.optBoolean("completed")) 1 else 0)
                        put("answered_at", o.optLong("at"))
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            val ach = root.optJSONArray("achievements")
            if (ach != null) {
                for (i in 0 until ach.length()) {
                    val o = ach.optJSONObject(i) ?: continue
                    val id = o.optString("id").take(100)
                    if (id.isBlank()) continue
                    db.insertWithOnConflict("achievements", null, ContentValues().apply {
                        put("id", id)
                        put("unlocked_at", o.optLong("at"))
                        put("seen", if (o.optBoolean("seen")) 1 else 0)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            val prog = root.optJSONArray("achievementProgress")
            if (prog != null) {
                for (i in 0 until prog.length()) {
                    val o = prog.optJSONObject(i) ?: continue
                    val id = o.optString("id").take(100)
                    if (id.isBlank()) continue
                    db.insertWithOnConflict("achievement_progress", null, ContentValues().apply {
                        put("id", id); put("value", o.optInt("value")); put("updated_at", o.optLong("at"))
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            val idx = root.optJSONArray("indexState")
            if (idx != null) {
                for (i in 0 until idx.length()) {
                    val o = idx.optJSONObject(i) ?: continue
                    val key = o.optString("key").take(200)
                    if (key.isBlank()) continue
                    db.insertWithOnConflict("index_state", null, ContentValues().apply {
                        put("key", key); put("value", o.optString("value").take(20000))
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        private const val VERSION = 4
        private fun dbPath(context: Context): File = File(context.filesDir, "osler.db")
    }
}
Dir, "osler.db")
    }
}
