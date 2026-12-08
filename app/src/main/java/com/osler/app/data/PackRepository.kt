package com.osler.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/** A subject inside a pack's question database. */
data class PackSubject(val id: Int, val name: String, val count: Int)

/** A system (topic) inside a pack's question database. */
data class PackSystem(val id: Int, val name: String, val count: Int)

/** One multiple-choice question, already detached from SQLite. */
data class PackQuestion(
    val id: Int,
    val stem: String,
    val explanation: String,
    val options: List<String>,
    val correctIndex: Int,
    val subjectId: Int,
    val systemId: Int,
    val title: String,
)

/**
 * Reads a pack's SQLite database (schema used by Osler packs: `Subjects`, `Systems`,
 * `Questions`, `Answers`). Every call opens the database read-only and closes it again, so an
 * imported pack can be replaced without keeping stale handles around.
 */
class PackRepository(context: Context) {
    private val store = PackStore(context)

    fun questionCount(pack: PackInfo): Int = withDb(pack) { db -> db.count("Questions") } ?: 0

    fun subjects(pack: PackInfo): List<PackSubject> = withDb(pack) { db ->
        val list = mutableListOf<PackSubject>()
        db.rawQuery("SELECT id, name, count FROM Subjects ORDER BY name", null).use { c ->
            while (c.moveToNext()) list += PackSubject(c.getInt(0), c.getString(1).orEmpty(), c.getInt(2))
        }
        list.map { s -> s.copy(count = if (s.count > 0) s.count else countForSubject(db, s.id)) }
    } ?: emptyList()

    fun systems(pack: PackInfo): List<PackSystem> = withDb(pack) { db ->
        val list = mutableListOf<PackSystem>()
        db.rawQuery("SELECT id, name, count FROM Systems ORDER BY name", null).use { c ->
            while (c.moveToNext()) list += PackSystem(c.getInt(0), c.getString(1).orEmpty(), c.getInt(2))
        }
        list.map { s -> s.copy(count = if (s.count > 0) s.count else countForSystem(db, s.id)) }
    } ?: emptyList()

    /** Questions in a pack, optionally limited to one subject (and/or one system). */
    fun questions(pack: PackInfo, subjectId: Int? = null, systemId: Int? = null): List<PackQuestion> = withDb(pack) { db ->
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (subjectId != null) { where += "q.subId = ?"; args += subjectId.toString() }
        if (systemId != null) { where += "q.sysId = ?"; args += systemId.toString() }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        val sql = """
            SELECT q.id, q.question, q.explanation, q.corrAns, q.subId, q.sysId, q.title
            FROM Questions q
            $clause
            ORDER BY q.id
        """.trimIndent()
        val out = mutableListOf<PackQuestion>()
        db.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(0)
                val options = answers(db, id)
                if (options.isEmpty()) continue
                val correctId = c.getInt(3)
                out += PackQuestion(
                    id = id,
                    stem = cleanHtml(c.getString(1)),
                    explanation = cleanHtml(c.getString(2)),
                    options = options.map { it.second },
                    correctIndex = options.indexOfFirst { it.first == correctId }.coerceAtLeast(0),
                    subjectId = c.getInt(4),
                    systemId = c.getInt(5),
                    title = c.getString(6).orEmpty(),
                )
            }
        }
        out
    } ?: emptyList()

    private fun answers(db: SQLiteDatabase, questionId: Int): List<Pair<Int, String>> {
        val list = mutableListOf<Pair<Int, String>>()
        db.rawQuery("SELECT answerId, answerText FROM Answers WHERE qId = ? ORDER BY answerId", arrayOf(questionId.toString())).use { c ->
            while (c.moveToNext()) {
                val text = cleanHtml(c.getString(1))
                if (text.isNotBlank()) list += c.getInt(0) to text
            }
        }
        return list
    }

    private fun countForSubject(db: SQLiteDatabase, id: Int): Int =
        db.rawQuery("SELECT COUNT(*) FROM Questions WHERE subId = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    private fun countForSystem(db: SQLiteDatabase, id: Int): Int =
        db.rawQuery("SELECT COUNT(*) FROM Questions WHERE sysId = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    private fun PackInfo.databaseFile(): File? = store.databaseFile(this)

    private inline fun <T> withDb(pack: PackInfo, block: (SQLiteDatabase) -> T): T? {
        val file = pack.databaseFile() ?: return null
        val db = runCatching { SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) }.getOrNull() ?: return null
        return try {
            runCatching { block(db) }.getOrNull()
        } finally {
            db.close()
        }
    }
}

private fun SQLiteDatabase.count(table: String): Int =
    rawQuery("SELECT COUNT(*) FROM $table", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

private val tagRx = Regex("<[^>]*>")
private val spaceRx = Regex("[ \\t\\r\\f\\u00A0]+")
private val blankLinesRx = Regex("\\n{3,}")

/** Turns the HTML snippets stored in pack databases into plain text. */
fun cleanHtml(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val withBreaks = raw
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p\\s*>"), "\n\n")
        .replace(Regex("(?i)<li\\s*>"), "• ")
    return tagRx.replace(withBreaks, "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&rsquo;", "'")
        .replace("&lsquo;", "'")
        .replace("&ldquo;", "\"")
        .replace("&rdquo;", "\"")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .lines()
        .joinToString("\n") { line -> spaceRx.replace(line, " ").trim() }
        .let { blankLinesRx.replace(it, "\n\n") }
        .trim()
}
