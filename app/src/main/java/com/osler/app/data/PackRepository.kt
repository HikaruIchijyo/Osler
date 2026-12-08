package com.osler.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/** A subject inside a pack's question database. */
data class PackSubject(val id: Int, val name: String, val count: Int)

/** A system (topic) inside a pack's question database. */
data class PackSystem(val id: Int, val name: String, val count: Int)

/** A navigation entry in a library pack's table of contents. */
data class LibraryEntry(val id: Int, val name: String, val docId: Int?, val depth: Int)

/** One article / note from a library pack. */
data class LibraryDoc(val id: Int, val title: String, val body: String)

/** One flashcard, already detached from SQLite. */
data class Flashcard(
    val id: Int,
    val front: String,
    val back: String,
    val deckId: Int,
    val title: String,
)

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

    /** Number of questions matching the ticked subjects and systems (blank = everything). */
    fun countQuestions(pack: PackInfo, subjectIds: List<Int>? = null, systemIds: List<Int>? = null): Int = withDb(pack) { db ->
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (!subjectIds.isNullOrEmpty()) {
            where += "subId IN (" + subjectIds.joinToString(",") { "?" } + ")"
            subjectIds.forEach { args += it.toString() }
        }
        if (!systemIds.isNullOrEmpty()) {
            where += "sysId IN (" + systemIds.joinToString(",") { "?" } + ")"
            systemIds.forEach { args += it.toString() }
        }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        var n = 0
        db.rawQuery("SELECT COUNT(*) FROM Questions $clause", args.toTypedArray()).use { c ->
            if (c.moveToFirst()) n = c.getInt(0)
        }
        n
    } ?: 0

    fun subjects(pack: PackInfo): List<PackSubject> = withDb(pack) { db ->
        val list = mutableListOf<PackSubject>()
        db.rawQuery("SELECT id, name, count FROM Subjects ORDER BY name", null).use { c ->
            while (c.moveToNext()) list += PackSubject(c.getInt(0), c.getString(1).orEmpty(), c.getInt(2))
        }
        // One grouped query instead of a COUNT per subject: a 30-subject pack drops from 30 scans to 1.
        val grouped = groupedCount(db, "subId")
        list.map { s -> s.copy(count = if (s.count > 0) s.count else grouped[s.id] ?: 0) }
    } ?: emptyList()

    fun systems(pack: PackInfo): List<PackSystem> = withDb(pack) { db ->
        val list = mutableListOf<PackSystem>()
        db.rawQuery("SELECT id, name, count FROM Systems ORDER BY name", null).use { c ->
            while (c.moveToNext()) list += PackSystem(c.getInt(0), c.getString(1).orEmpty(), c.getInt(2))
        }
        val grouped = groupedCount(db, "sysId")
        list.map { s -> s.copy(count = if (s.count > 0) s.count else grouped[s.id] ?: 0) }
    } ?: emptyList()

    /**
     * Questions in a pack, optionally limited to one subject (and/or one system).
     *
     * A pack can hold thousands of questions, so this reads questions and their answers in one
     * joined query instead of running a second query per question.
     */
    fun questions(
        pack: PackInfo,
        subjectIds: List<Int>? = null,
        systemIds: List<Int>? = null,
        limit: Int = 0,
        questionIds: Collection<Int>? = null,
    ): List<PackQuestion> = withDb(pack) { db ->
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        // Ids are ints, so they are inlined (no bind-variable limit for large review sets).
        if (questionIds != null) where += "q.id IN (" + questionIds.joinToString(",").ifEmpty { "-1" } + ")"
        if (!subjectIds.isNullOrEmpty()) {
            where += "q.subId IN (" + subjectIds.joinToString(",") { "?" } + ")"
            subjectIds.forEach { args += it.toString() }
        }
        if (!systemIds.isNullOrEmpty()) {
            where += "q.sysId IN (" + systemIds.joinToString(",") { "?" } + ")"
            systemIds.forEach { args += it.toString() }
        }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        val cap = if (limit > 0) "LIMIT $limit" else ""
        val sql = """
            SELECT q.id, q.question, q.explanation, q.corrAns, q.subId, q.sysId, q.title,
                   a.answerId, a.answerText
            FROM Questions q
            LEFT JOIN Answers a ON a.qId = q.id
            $clause
            ORDER BY q.id, a.answerId
            $cap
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

    /**
     * Cards in a flashcard pack. A flashcard database uses the question-bank layout (front =
     * `question`, back = `explanation`), so the same rows are read without touching `Answers`.
     */
    fun flashcards(pack: PackInfo, subjectIds: List<Int>? = null): List<Flashcard> = withDb(pack) { db ->
        val where = if (subjectIds.isNullOrEmpty()) "" else "WHERE subId IN (" + subjectIds.joinToString(",") { "?" } + ")"
        val args = subjectIds?.map { it.toString() }?.toTypedArray()
        val out = ArrayList<Flashcard>()
        db.rawQuery(
            "SELECT id, question, explanation, subId, title FROM Questions $where ORDER BY id",
            args,
        ).use { c ->
            while (c.moveToNext()) {
                out += Flashcard(
                    id = c.getInt(0),
                    front = cleanHtml(c.getString(1)),
                    back = cleanHtml(c.getString(2)),
                    deckId = c.getInt(3),
                    title = c.getString(4).orEmpty(),
                )
            }
        }
        out
    } ?: emptyList()

    private fun groupedCount(db: SQLiteDatabase, column: String): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        runCatching {
            db.rawQuery("SELECT $column, COUNT(*) FROM Questions GROUP BY $column", null).use { c ->
                while (c.moveToNext()) out[c.getInt(0)] = c.getInt(1)
            }
        }
        return out
    }

    /** Names of the tables in a pack's database; empty when the database can't be opened. */
    fun tables(pack: PackInfo): Set<String> = withDb(pack) { db ->
        val out = mutableSetOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
            while (c.moveToNext()) out += c.getString(0).orEmpty()
        }
        out
    } ?: emptySet()

    /**
     * One level of a library's table of contents. When `TOC` has a `parentId` column only that
     * level is read (large libraries hold hundreds of thousands of rows), otherwise the whole TOC
     * is listed flat. Packs without a `TOC` fall back to `Docs`, and Lexi-Drugs / VisualDX
     * databases are read from their own tables so every imported library type opens.
     */
    fun libraryEntries(pack: PackInfo, parentId: Int = 0): List<LibraryEntry> = withDb(pack) { db ->
        val out = mutableListOf<LibraryEntry>()
        val toc = tableName(db, "TOC")
        if (toc != null) {
            val cols = columns(db, toc).map { it.lowercase() }.toSet()
            val hasParent = "parentid" in cols
            val where = if (hasParent) "WHERE IFNULL(parentId, 0) = ?" else ""
            val args = if (hasParent) arrayOf(parentId.toString()) else null
            val order = if ("section" in cols) "section, id" else "id"
            db.rawQuery("SELECT id, name, docId FROM \"$toc\" $where ORDER BY $order", args).use { c ->
                while (c.moveToNext()) {
                    val docId = if (c.isNull(2)) null else c.getInt(2).takeIf { it > 0 }
                    out += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), docId, 0)
                }
            }
            return@withDb out
        }
        val docs = tableName(db, "Docs")
        if (docs != null) {
            db.rawQuery("SELECT id, title FROM \"$docs\" ORDER BY title", null).use { c ->
                while (c.moveToNext()) out += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(0), 0)
            }
            return@withDb out
        }
        // Lexi-Drugs style: one `document` row per monograph.
        val document = tableName(db, "document")
        if (document != null) {
            db.rawQuery("SELECT id, title FROM \"$document\" ORDER BY title", null).use { c ->
                while (c.moveToNext()) out += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(0), 0)
            }
            return@withDb out
        }
        // VisualDX style: the browse list is the diagnosis list.
        val diagnoses = tableName(db, "Diagnoses")
        if (diagnoses != null) {
            db.rawQuery("SELECT id, dName FROM \"$diagnoses\" ORDER BY dName", null).use { c ->
                while (c.moveToNext()) out += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(0), 0)
            }
        }
        out
    } ?: emptyList()

    /** Reads one article from any supported library layout. */
    fun libraryDoc(pack: PackInfo, docId: Int): LibraryDoc? = withDb(pack) { db ->
        val docs = tableName(db, "Docs")
        if (docs != null) {
            db.rawQuery("SELECT id, title, doc FROM \"$docs\" WHERE id = ?", arrayOf(docId.toString())).use { c ->
                if (c.moveToFirst()) return@withDb LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), cleanHtml(c.getString(2)))
            }
        }
        val document = tableName(db, "document")
        if (document != null) {
            var title = ""
            db.rawQuery("SELECT title FROM \"$document\" WHERE id = ?", arrayOf(docId.toString())).use { c ->
                if (c.moveToFirst()) title = cleanHtml(c.getString(0))
            }
            val field = tableName(db, "field")
            if (field != null) {
                val labels = viewFieldLabels(db)
                val body = StringBuilder()
                db.rawQuery(
                    """
                    SELECT fieldtype_id, content FROM "$field"
                    WHERE document_id = ?
                    ORDER BY CASE WHEN fieldtype_id = 14 THEN 0 ELSE 1 END, id
                    """.trimIndent(),
                    arrayOf(docId.toString()),
                ).use { c ->
                    while (c.moveToNext()) {
                        val typeId = c.getInt(0)
                        val text = cleanHtml(c.getString(1))
                        if (text.isBlank()) continue
                        val label = labels[typeId].orEmpty()
                        // Skip repeating the title as a "Name" field body.
                        if (typeId == 14 && text.equals(title, ignoreCase = true)) continue
                        if (label.isNotBlank() && typeId != 14) body.append(label).append("\n")
                        body.append(text).append("\n\n")
                    }
                }
                if (body.isNotBlank()) return@withDb LibraryDoc(docId, title, body.toString().trim())
            }
            return@withDb LibraryDoc(docId, title, "")
        }
        val diagnoses = tableName(db, "Diagnoses")
        if (diagnoses != null && tableName(db, "Documents") != null) {
            var title = ""
            db.rawQuery("SELECT dName FROM \"$diagnoses\" WHERE id = ?", arrayOf(docId.toString())).use { c ->
                if (c.moveToFirst()) title = cleanHtml(c.getString(0))
            }
            val body = StringBuilder()
            val moduleIds = mutableListOf<Pair<Int, String>>()
            val hasModules = tableName(db, "Modules") != null
            val modSql = if (hasModules) {
                "SELECT dm.id, m.longName FROM DiagnosesModules dm LEFT JOIN Modules m ON m.id = dm.moduleId WHERE dm.diagnosisId = ? ORDER BY dm.id"
            } else {
                "SELECT id, '' FROM DiagnosesModules WHERE diagnosisId = ? ORDER BY id"
            }
            runCatching {
                db.rawQuery(modSql, arrayOf(docId.toString())).use { c ->
                    while (c.moveToNext()) moduleIds += c.getInt(0) to cleanHtml(c.getString(1))
                }
            }
            if (moduleIds.isEmpty()) {
                // Fallback: some VisualDX-shaped DBs may not have DiagnosesModules join shape.
                runCatching {
                    db.rawQuery("SELECT id FROM DiagnosesModules WHERE diagnosisId = ? ORDER BY id LIMIT 1", arrayOf(docId.toString())).use { c ->
                        if (c.moveToFirst()) moduleIds += c.getInt(0) to ""
                    }
                }
            }
            val images = visualDxImages(db, moduleIds.map { it.first })
            for ((index, pair) in moduleIds.withIndex()) {
                val (moduleId, moduleName) = pair
                if (moduleIds.size > 1 && moduleName.isNotBlank()) {
                    if (index > 0) body.append("\n")
                    body.append("Module: ").append(moduleName).append("\n\n")
                }
                db.rawQuery("SELECT fieldId, doc FROM Documents WHERE diagnosesModulesId = ? ORDER BY fieldId", arrayOf(moduleId.toString())).use { c ->
                    while (c.moveToNext()) {
                        val label = visualDxField(c.getInt(0))
                        val text = cleanHtml(c.getString(1))
                        if (text.isNotBlank()) body.append(if (label.isEmpty()) "" else "$label\n").append(text).append("\n\n")
                    }
                }
                val modImages = images[moduleId].orEmpty()
                if (modImages.isNotEmpty()) {
                    body.append("Images\n")
                    modImages.forEach { img -> body.append("• ").append(img).append("\n") }
                    body.append("\n")
                }
            }
            return@withDb LibraryDoc(docId, title, body.toString().trim())
        }
        null
    }

    fun searchLibrary(pack: PackInfo, query: String): List<LibraryDoc> = withDb(pack) { db ->
        if (query.isBlank()) return@withDb emptyList()
        val like = "%$query%"
        val out = mutableListOf<LibraryDoc>()
        val docs = tableName(db, "Docs")
        if (docs != null) {
            db.rawQuery("SELECT id, title, doc FROM \"$docs\" WHERE title LIKE ? OR doc LIKE ? ORDER BY title LIMIT 60", arrayOf(like, like)).use { c ->
                while (c.moveToNext()) out += LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), cleanHtml(c.getString(2)))
            }
            return@withDb out
        }
        val document = tableName(db, "document")
        if (document != null) {
            val field = tableName(db, "field")
            val sql = if (field != null) {
                """
                SELECT d.id, d.title
                FROM "$document" d
                WHERE d.title LIKE ?
                   OR EXISTS (SELECT 1 FROM "$field" f WHERE f.document_id = d.id AND f.content LIKE ? LIMIT 1)
                ORDER BY d.title LIMIT 60
                """.trimIndent()
            } else {
                "SELECT id, title FROM \"$document\" WHERE title LIKE ? ORDER BY title LIMIT 60"
            }
            val args = if (field != null) arrayOf(like, like) else arrayOf(like)
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) out += LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), "")
            }
            return@withDb out
        }
        val diagnoses = tableName(db, "Diagnoses")
        if (diagnoses != null) {
            db.rawQuery("SELECT id, dName FROM \"$diagnoses\" WHERE dName LIKE ? ORDER BY dName LIMIT 60", arrayOf(like)).use { c ->
                while (c.moveToNext()) out += LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), "")
            }
        }
        out
    } ?: emptyList()

    private fun viewFieldLabels(db: SQLiteDatabase): Map<Int, String> {
        val viewfield = tableName(db, "viewfield") ?: return emptyMap()
        val out = mutableMapOf<Int, String>()
        runCatching {
            db.rawQuery("SELECT fieldtype_id, label FROM \"$viewfield\" ORDER BY sequence", null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getInt(0)
                    val label = cleanHtml(c.getString(1))
                    if (label.isNotBlank()) out.putIfAbsent(id, label)
                }
            }
        }
        return out
    }

    private fun visualDxImages(db: SQLiteDatabase, moduleIds: List<Int>): Map<Int, List<String>> {
        if (moduleIds.isEmpty() || tableName(db, "Images") == null) return emptyMap()
        val out = mutableMapOf<Int, MutableList<String>>()
        val ids = moduleIds.joinToString(",")
        runCatching {
            db.rawQuery("SELECT diagnosesModulesId, imageId, copyRight FROM Images WHERE diagnosesModulesId IN ($ids) ORDER BY imageId", null).use { c ->
                while (c.moveToNext()) {
                    val modId = c.getInt(0)
                    val imageId = c.getString(1).orEmpty().trim()
                    val copyright = cleanHtml(c.getString(2))
                    if (imageId.isBlank()) continue
                    val line = if (copyright.isBlank()) "Image $imageId (Medium/$imageId.jpg)" else "Image $imageId (Medium/$imageId.jpg) — $copyright"
                    out.getOrPut(modId) { mutableListOf() } += line
                }
            }
        }
        return out
    }

    private fun visualDxField(id: Int): String = when (id) {
        1 -> "ICD codes"; 2 -> "Synopsis"; 3 -> "Look for"; 4 -> "Diagnostic pearls"
        5 -> "Differential diagnosis & pitfalls"; 6 -> "Best tests"; 7 -> "Management pearls"
        8 -> "Therapy"; 9 -> "References"; 10 -> "Associated findings"; 11 -> "Associated medications"
        else -> ""
    }

    private fun tableName(db: SQLiteDatabase, name: String): String? =
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND lower(name) = lower(?) LIMIT 1", arrayOf(name))
            .use { if (it.moveToFirst()) it.getString(0) else null }

    private fun columns(db: SQLiteDatabase, table: String): List<String> {
        val out = mutableListOf<String>()
        runCatching {
            db.rawQuery("PRAGMA table_info(\"$table\")", null).use { c ->
                while (c.moveToNext()) c.getString(1)?.let { out += it }
            }
        }
        return out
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
private val blockOpenRx = Regex("(?i)<(p|div|section|article|header|footer|table|thead|tbody|tr|ul|ol|h[1-6])\\b[^>]*>")
private val blockCloseRx = Regex("(?i)</(p|div|section|article|header|footer|table|thead|tbody|ul|ol|h[1-6])\\s*>")
private val rowCloseRx = Regex("(?i)</tr\\s*>")
private val cellRx = Regex("(?i)</?(td|th)\\b[^>]*>")
private val liRx = Regex("(?i)<li\\b[^>]*>")
private val liEndRx = Regex("(?i)</li\\s*>")
private val spaceRx = Regex("[ \\t\\r\\f\\u00A0]+")
private val blankLinesRx = Regex("\\n{3,}")
private val numEntityRx = Regex("&#(x?[0-9a-fA-F]+);")

/** Turns the HTML snippets stored in pack databases into readable plain text. */
fun cleanHtml(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val withBreaks = raw
        .replace(brRx, "\n")
        .replace(liRx, "\n• ")
        .replace(liEndRx, "\n")
        .replace(rowCloseRx, "\n")
        .replace(cellRx, "  ")
        .replace(blockCloseRx, "\n")
        .replace(blockOpenRx, "\n")
    val stripped = tagRx.replace(withBreaks, "")
        .replace("&nbsp;", " ").replace("&#160;", " ")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#34;", "\"")
        .replace("&#39;", "'").replace("&#x27;", "'").replace("&apos;", "'")
        .replace("&rsquo;", "'").replace("&lsquo;", "'").replace("&#8217;", "'").replace("&#8216;", "'")
        .replace("&ldquo;", "\"").replace("&rdquo;", "\"").replace("&#8220;", "\"").replace("&#8221;", "\"")
        .replace("&mdash;", "—").replace("&#8212;", "—")
        .replace("&ndash;", "–").replace("&#8211;", "–")
        .replace("&bull;", "•").replace("&#8226;", "•")
        .replace("&deg;", "°").replace("&times;", "×").replace("&divide;", "÷")
        .replace("&plusmn;", "±").replace("&micro;", "µ")
        .replace("&hellip;", "…").replace("&trade;", "™")
        .replace("&copy;", "©").replace("&reg;", "®")
        .replace("&frac12;", "½").replace("&frac14;", "¼").replace("&frac34;", "¾")
    val decoded = numEntityRx.replace(stripped) { m ->
        val v = m.groupValues[1]
        runCatching {
            val code = if (v.startsWith("x", true)) v.drop(1).toInt(16) else v.toInt(10)
            if (code in 0..0x10FFFF) String(Character.toChars(code)) else m.value
        }.getOrDefault(m.value)
    }
    return decoded
        .lines()
        .joinToString("\n") { line -> spaceRx.replace(line, " ").trim() }
        .let { blankLinesRx.replace(it, "\n\n") }
        .trim()
}
