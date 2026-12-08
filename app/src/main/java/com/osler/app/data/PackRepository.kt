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

    /**
     * Questions in a pack, optionally limited to one subject (and/or one system).
     *
     * A pack can hold thousands of questions, so this reads questions and their answers in one
     * joined query instead of running a second query per question.
     */
    fun questions(pack: PackInfo, subjectId: Int? = null, systemId: Int? = null): List<PackQuestion> = withDb(pack) { db ->
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (subjectId != null) { where += "q.subId = ?"; args += subjectId.toString() }
        if (systemId != null) { where += "q.sysId = ?"; args += systemId.toString() }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        val sql = """
            SELECT q.id, q.question, q.explanation, q.corrAns, q.subId, q.sysId, q.title,
                   a.answerId, a.answerText
            FROM Questions q
            LEFT JOIN Answers a ON a.qId = q.id
            $clause
            ORDER BY q.id, a.answerId
        """.trimIndent()
        val out = ArrayList<PackQuestion>()
        val options = ArrayList<Pair<Int, String>>()
        var id = Int.MIN_VALUE
        var stem = ""
        var explanation = ""
        var correctId = 0
        var subId = 0
        var sysId = 0
        var title = ""

        fun flush() {
            if (id == Int.MIN_VALUE || options.isEmpty()) return
            out += PackQuestion(
                id = id,
                stem = stem,
                explanation = explanation,
                options = options.map { it.second },
                correctIndex = options.indexOfFirst { it.first == correctId }.coerceAtLeast(0),
                subjectId = subId,
                systemId = sysId,
                title = title,
            )
        }

        db.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                val rowId = c.getInt(0)
                if (rowId != id) {
                    flush()
                    options.clear()
                    id = rowId
                    stem = cleanHtml(c.getString(1))
                    explanation = cleanHtml(c.getString(2))
                    correctId = c.getInt(3)
                    subId = c.getInt(4)
                    sysId = c.getInt(5)
                    title = c.getString(6).orEmpty()
                }
                if (!c.isNull(7)) {
                    val text = cleanHtml(c.getString(8))
                    if (text.isNotBlank()) options += c.getInt(7) to text
                }
            }
        }
        flush()
        out
    } ?: emptyList()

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
private val brRx = Regex("(?i)<br\\s*/?>")
private val paraRx = Regex("(?i)</p\\s*>")
private val liRx = Regex("(?i)<li\\s*>")
private val spaceRx = Regex("[ \\t\\r\\f\\u00A0]+")
private val blankLinesRx = Regex("\\n{3,}")

/** Turns the HTML snippets stored in pack databases into plain text. */
fun cleanHtml(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val withBreaks = raw
        .replace(brRx, "\n")
        .replace(paraRx, "\n\n")
        .replace(liRx, "• ")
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
