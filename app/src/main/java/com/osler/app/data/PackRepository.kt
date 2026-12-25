package com.osler.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.concurrent.CancellationException

private const val PACK_LOG = "OslerPack"

/** Keep logcat output and the in-app Logs screen in sync — search failures must be visible there. */
private fun packW(what: String, detail: String = "", tr: Throwable? = null) {
    Log.w(PACK_LOG, if (detail.isBlank()) what else "$what: $detail", tr)
    AppLog.w("Pack", what, detail, tr)
}

private fun packE(what: String, detail: String = "", tr: Throwable? = null) {
    Log.e(PACK_LOG, if (detail.isBlank()) what else "$what: $detail", tr)
    AppLog.e("Pack", what, detail, tr)
}

private fun packI(what: String, detail: String = "") {
    Log.i(PACK_LOG, if (detail.isBlank()) what else "$what: $detail")
    AppLog.i("Pack", what, detail)
}

/** Debug-only: expected conditions (a pack with a different schema) that are not failures. */
private fun packD(what: String, detail: String = "") {
    Log.d(PACK_LOG, if (detail.isBlank()) what else "$what: $detail")
}

/** A subject inside a pack's question database. */
data class PackSubject(val id: Int, val name: String, val count: Int)

/** A system (topic) inside a pack's question database. */
data class PackSystem(val id: Int, val name: String, val count: Int)

/** A navigation entry in a library pack's table of contents. */
data class LibraryEntry(val id: Int, val name: String, val docId: Int?, val depth: Int)

/** One article / note from a library pack. */
data class LibraryDoc(val id: Int, val title: String, val body: String)

/** One chapter (drug list) in a Lexi-style reference database. */
data class DrugChapter(val id: Int, val title: String, val docCount: Int)

/** One drug or reference document inside a Lexi-style database. */
data class DrugEntry(val id: Int, val title: String, val chapterId: Int)

/** A labelled block of a drug monograph. */
data class DrugSection(val label: String, val body: String)

/** A parsed drug monograph, ready for the reader. */
data class DrugMonograph(val id: Int, val title: String, val chapter: String, val sections: List<DrugSection>)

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

/** A question found by the global search, with just enough to show and open it. */
data class QuestionHit(
    val id: Int,
    val stem: String,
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

    /** Lightweight candidate for QOTD selection (no full question body scan). */
    data class QuestionRef(val id: Int, val title: String = "", val stemPreview: String = "")

    private fun refFromRow(id: Int, title: String?, question: String?): QuestionRef {
        val stem = cleanHtml(question).replace(Regex("\\s+"), " ").trim().take(140)
        return QuestionRef(id, title.orEmpty(), stem)
    }

    fun questionRefAt(pack: PackInfo, index: Int): QuestionRef? = withDb(pack) { db ->
        val safe = index.coerceAtLeast(0)
        db.rawQuery(
            "SELECT id, title, question FROM Questions ORDER BY id LIMIT 1 OFFSET ?",
            arrayOf(safe.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return@use null
            refFromRow(c.getInt(0), c.getString(1), c.getString(2))
        }
    }

    fun questionRefsByIds(pack: PackInfo, ids: Collection<Int>): List<QuestionRef> = withDb(pack) { db ->
        if (ids.isEmpty()) return@withDb emptyList<QuestionRef>()
        val safeIds = ids.filter { it > 0 }.distinct().take(2000)
        if (safeIds.isEmpty()) return@withDb emptyList<QuestionRef>()
        val out = ArrayList<QuestionRef>(safeIds.size)
        val placeholders = safeIds.joinToString(",") { "?" }
        val args = safeIds.map { it.toString() }.toTypedArray()
        db.rawQuery("SELECT id, title, question FROM Questions WHERE id IN ($placeholders)", args).use { c ->
            while (c.moveToNext()) {
                out += refFromRow(c.getInt(0), c.getString(1), c.getString(2))
            }
        }
        out
    } ?: emptyList()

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

    /** Lightweight id picker for session start: avoids loading full stems/options for whole banks. */
    fun pickQuestionIds(
        pack: PackInfo,
        subjectIds: List<Int>? = null,
        systemIds: List<Int>? = null,
        count: Int = 0,
    ): List<Int> = withDb(pack) { db ->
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
        val ids = ArrayList<Int>()
        db.rawQuery("SELECT id FROM Questions $clause ORDER BY id", args.toTypedArray()).use { c ->
            while (c.moveToNext()) ids += c.getInt(0)
        }
        val wanted = count.coerceAtLeast(0)
        if (wanted <= 0 || ids.size <= wanted) ids.shuffled() else ids.shuffled().take(wanted)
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
        val safeLimit = limit.coerceAtLeast(0)
        val cap = if (safeLimit > 0) "LIMIT $safeLimit" else ""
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
     * Explicit question links stored in the optional `refs` column of `Questions`: a
     * comma/space-separated list of question ids. Returns an empty map when the column is
     * missing or the database can't be opened.
     */
    fun questionRefs(pack: PackInfo): Map<Int, List<Int>> = withDb(pack) { db ->
        val cols = runCatching { columns(db, "Questions") }.getOrDefault(emptyList())
        if ("refs" !in cols.map { it.lowercase() }) return@withDb emptyMap()
        val out = HashMap<Int, List<Int>>()
        db.rawQuery("SELECT id, refs FROM \"Questions\" WHERE refs IS NOT NULL AND trim(refs) != ''", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(0)
                val raw = c.getString(1).orEmpty()
                val refs = raw.split(Regex("[,\\s]+")).mapNotNull { it.toIntOrNull() }.filter { it > 0 }
                if (refs.isNotEmpty()) out[id] = refs
            }
        }
        out
    } ?: emptyMap()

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
        val col = ident(column)
        runCatching {
            db.rawQuery("SELECT $col, COUNT(*) FROM Questions GROUP BY $col", null).use { c ->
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
            val order = if ("section" in cols) "section, id" else "id"
            fun readToc(where: String, args: Array<String>?, orderBy: String = order): List<LibraryEntry> {
                val items = mutableListOf<LibraryEntry>()
                db.rawQuery("SELECT id, name, docId FROM ${ident(toc)} $where ORDER BY $orderBy", args).use { c ->
                    while (c.moveToNext()) {
                        val docId = if (c.isNull(2)) null else c.getInt(2).takeIf { it > 0 }
                        items += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), docId, 0)
                    }
                }
                return items
            }
            // CAST(? AS INTEGER): parentId is stored as integer in some packs (e.g. ETG) but rawQuery
            // binds args as strings; without the cast the comparison can miss and return no rows.
            val items = if (hasParent && parentId == 0) {
                // Fast path for huge flat roots (UpToDate: 28 sections + ~20k leaf articles at root).
                // Load sections first (small), then articles A-Z, so we avoid loading+sorting one giant list in Kotlin.
                val sections = readToc(
                    "WHERE CAST(IFNULL(parentId, 0) AS INTEGER) = 0 AND (docId IS NULL OR docId = 0)",
                    null,
                    order,
                )
                val articles = readToc(
                    "WHERE CAST(IFNULL(parentId, 0) AS INTEGER) = 0 AND docId IS NOT NULL AND docId != 0",
                    null,
                    "name COLLATE NOCASE, id",
                )
                val combined = ArrayList<LibraryEntry>(sections.size + articles.size)
                combined.addAll(sections)
                combined.addAll(articles)
                if (combined.isNotEmpty()) combined else readToc("", null)
            } else if (hasParent) {
                readToc("WHERE CAST(IFNULL(parentId, 0) AS INTEGER) = CAST(? AS INTEGER)", arrayOf(parentId.toString()))
            } else {
                readToc("", null)
            }
            val ordered = if (parentId == 0 && items.size > 500 && !(hasParent)) {
                items.sortedWith(compareBy({ it.docId != null }, { it.name.lowercase(Locale.ROOT) }))
            } else items
            if (ordered.isNotEmpty()) return@withDb ordered
        }
        val docs = tableName(db, "Docs")
        if (docs != null) {
            db.rawQuery("SELECT id, title FROM ${ident(docs)} ORDER BY title", null).use { c ->
                while (c.moveToNext()) out += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(0), 0)
            }
            return@withDb out
        }
        // Lexi-Drugs style: one `document` row per monograph.
        val document = tableName(db, "document")
        if (document != null) {
            db.rawQuery("SELECT id, title FROM ${ident(document)} ORDER BY title", null).use { c ->
                while (c.moveToNext()) out += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(0), 0)
            }
            return@withDb out
        }
        // VisualDX style: the browse list is the diagnosis list.
        val diagnoses = tableName(db, "Diagnoses")
        if (diagnoses != null) {
            db.rawQuery("SELECT id, dName FROM ${ident(diagnoses)} ORDER BY dName", null).use { c ->
                while (c.moveToNext()) out += LibraryEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(0), 0)
            }
        }
        out
    } ?: emptyList()

    /** Reads one article from any supported library layout. */

    fun libraryDoc(pack: PackInfo, docId: Int): LibraryDoc = withDbThrow(pack) { db ->
        val docs = tableName(db, "Docs")
        if (docs != null) {
            db.rawQuery("SELECT id, title, doc FROM ${ident(docs)} WHERE id = CAST(? AS INTEGER)", arrayOf(docId.toString())).use { c ->
                if (c.moveToFirst()) {
                    val body = c.getString(2).orEmpty()
                    Log.d(PACK_LOG, "docs row $docId read: ${body.length} chars")
                    return@withDbThrow LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), cleanHtml(body))
                }
            }
            Log.w(PACK_LOG, "docs table has no row with id $docId in ${pack.folderName}")

            // Some packs reference articles by TOC row id; resolve TOC -> docId/title, then load doc.
            val toc = tableName(db, "TOC")
            if (toc != null) {
                val cols = columns(db, toc).map { it.lowercase() }.toSet()
                val hasDocId = "docid" in cols
                val hasName = "name" in cols
                if (hasDocId) {
                    val row = db.rawQuery(
                        "SELECT ${if (hasName) "name" else "''"}, docId FROM ${ident(toc)} WHERE id = CAST(? AS INTEGER) LIMIT 1",
                        arrayOf(docId.toString()),
                    ).use { c -> if (c.moveToFirst()) (c.getString(0).orEmpty() to if (c.isNull(1)) null else c.getInt(1)) else null }
                    if (row != null) {
                        val (tocName, tocDocId) = row
                        if (tocDocId != null && tocDocId > 0) {
                            db.rawQuery("SELECT id, title, doc FROM ${ident(docs)} WHERE id = CAST(? AS INTEGER)", arrayOf(tocDocId.toString())).use { c ->
                                if (c.moveToFirst()) {
                                    val body = c.getString(2).orEmpty()
                                    Log.i(PACK_LOG, "resolved TOC row $docId -> doc $tocDocId (${body.length} chars)")
                                    return@withDbThrow LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), cleanHtml(body))
                                }
                            }
                        }
                        // Last resort: match by title.
                        val name = tocName.trim()
                        if (name.isNotBlank()) {
                            db.rawQuery("SELECT id, title, doc FROM ${ident(docs)} WHERE lower(title) = lower(?) LIMIT 1", arrayOf(name)).use { c ->
                                if (c.moveToFirst()) {
                                    val body = c.getString(2).orEmpty()
                                    Log.i(PACK_LOG, "resolved TOC row $docId by title -> doc ${c.getInt(0)}")
                                    return@withDbThrow LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), cleanHtml(body))
                                }
                            }
                        }
                    }
                }
            }

            val count = runCatching { db.rawQuery("SELECT COUNT(*) FROM ${ident(docs)}", null).use { c -> if (c.moveToFirst()) c.getInt(0) else -1 } }.getOrDefault(-1)
            error("Article #$docId was not found in ${pack.title} ($count docs available).")
        }
        val document = tableName(db, "document")
        if (document != null) {
            var title = ""
            db.rawQuery("SELECT title FROM ${ident(document)} WHERE id = CAST(? AS INTEGER)", arrayOf(docId.toString())).use { c ->
                if (c.moveToFirst()) title = cleanHtml(c.getString(0))
            }
            val field = tableName(db, "field")
            if (field != null) {
                val labels = viewFieldLabels(db)
                val body = StringBuilder()
                db.rawQuery(
                    """
                    SELECT fieldtype_id, content FROM ${ident(field)}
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
                if (body.isNotBlank()) return@withDbThrow LibraryDoc(docId, title, body.toString().trim())
            }
            return@withDbThrow LibraryDoc(docId, title, "")
        }
        val diagnoses = tableName(db, "Diagnoses")
        if (diagnoses != null && tableName(db, "Documents") != null) {
            var title = ""
            db.rawQuery("SELECT dName FROM ${ident(diagnoses)} WHERE id = ?", arrayOf(docId.toString())).use { c ->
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
            return@withDbThrow LibraryDoc(docId, title, body.toString().trim())
        }
        val tables = tableName(db, "Docs") ?: tableName(db, "document") ?: tableName(db, "Diagnoses") ?: "none"
        error("This pack has no readable article body for #$docId (source: $tables).")
    }

    /** Questions whose stem or explanation contains [query], for the global search. */
    fun searchQuestions(pack: PackInfo, query: String, limit: Int = 40): List<QuestionHit> = withDb(pack) { db ->
        if (query.isBlank()) return@withDb emptyList()
        val like = "%$query%"
        val out = mutableListOf<QuestionHit>()
        db.rawQuery(
            "SELECT id, question, title FROM Questions WHERE question LIKE ? OR explanation LIKE ? ORDER BY id LIMIT $limit",
            arrayOf(like, like),
        ).use { c ->
            while (c.moveToNext()) {
                out += QuestionHit(
                    id = c.getInt(0),
                    stem = cleanHtml(c.getString(1)),
                    title = c.getString(2).orEmpty(),
                )
            }
        }
        out
    } ?: emptyList()

    fun searchLibrary(pack: PackInfo, query: String): List<LibraryDoc> = withDb(pack) { db ->
        val q = query.trim()
        if (q.length < 2) return@withDb emptyList()
        val out = LinkedHashMap<Int, LibraryDoc>()
        fun add(id: Int, title: String, body: String) {
            if (id > 0 && out.size < 60) out.getOrPut(id) { LibraryDoc(id, cleanHtml(title), cleanHtml(body)) }
        }

        // Most packs ship a Search table: FTS (eTG) or a plain text table (UpToDate).
        // Use it instead of scanning a multi-gigabyte Docs table on every keystroke.
        val search = tableName(db, "Search")
        if (search != null) {
            val cols = columns(db, search).map { it.lowercase() }.toSet()
            val textCol = listOf("text", "title", "name").firstOrNull { it in cols }
            val idCol = listOf("contentid", "docid", "document_id", "id").firstOrNull { it in cols }
            val bodyCol = listOf("content", "body").firstOrNull { it in cols }
            val select = listOf(
                if (idCol == null) "rowid" else ident(idCol),
                if (textCol == null) "''" else ident(textCol),
                if (bodyCol == null) "''" else "substr(${ident(bodyCol)}, 1, 400)",
            ).joinToString(", ")
            val rows = mutableListOf<Triple<Int, String, String>>()
            if (isFtsTable(db, search) && textCol != null) {
                runCatching {
                    db.rawQuery("SELECT $select FROM ${ident(search)} WHERE ${ident(search)} MATCH ? LIMIT 60", arrayOf(ftsQuery(q))).use { c ->
                        while (c.moveToNext()) rows += Triple(c.getInt(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                    }
                }.onFailure { packW("Search MATCH failed", "table=$search: ${it.message}", it) }
            }
            if (rows.isEmpty() && textCol != null) {
                db.rawQuery("SELECT $select FROM ${ident(search)} WHERE ${ident(textCol)} LIKE ? LIMIT 60", arrayOf("%$q%")).use { c ->
                    while (c.moveToNext()) rows += Triple(c.getInt(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                }
            }
            rows.forEach { (id, title, body) -> add(id, title, body) }
        }

        // UpToDate keeps an FTS index over TOC names; title matches there are instant.
        val tocFts = tableName(db, "toc_fts")
        if (tocFts != null && out.size < 60) {
            runCatching {
                db.rawQuery(
                    "SELECT t.id, t.name, t.docId FROM ${ident(tocFts)} f JOIN \"TOC\" t ON t.rowid = f.rowid WHERE ${ident(tocFts)} MATCH ? ORDER BY rank LIMIT 60",
                    arrayOf(ftsQuery(q)),
                ).use { c ->
                    while (c.moveToNext() && out.size < 60) {
                        val docId = if (c.isNull(2)) 0 else c.getInt(2)
                        if (docId > 0) add(docId, c.getString(1).orEmpty(), "")
                    }
                }
            }.onFailure { packW("TOC MATCH failed", "table=$tocFts: ${it.message}", it) }
        }
        if (out.size >= 60) return@withDb out.values.toList()

        val like = "%$q%"
        val docs = tableName(db, "Docs")
        if (docs != null && out.size < 60) {
            val room = 60 - out.size
            db.rawQuery(
                "SELECT id, title, substr(doc, 1, 400) FROM ${ident(docs)} WHERE title LIKE ? OR doc LIKE ? ORDER BY title LIMIT $room",
                arrayOf(like, like),
            ).use { c ->
                while (c.moveToNext()) out.getOrPut(c.getInt(0)) { LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), cleanHtml(c.getString(2))) }
            }
            return@withDb out.values.toList()
        }
        val document = tableName(db, "document")
        if (document != null) {
            val field = tableName(db, "field")
            val sql = if (field != null) {
                """
                SELECT d.id, d.title
                FROM ${ident(document)} d
                WHERE d.title LIKE ?
                   OR EXISTS (SELECT 1 FROM ${ident(field)} f WHERE f.document_id = d.id AND f.content LIKE ? LIMIT 1)
                ORDER BY d.title LIMIT 60
                """.trimIndent()
            } else {
                "SELECT id, title FROM ${ident(document)} WHERE title LIKE ? ORDER BY title LIMIT 60"
            }
            val args = if (field != null) arrayOf(like, like) else arrayOf(like)
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) out.getOrPut(c.getInt(0)) { LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), "") }
            }
            return@withDb out.values.toList()
        }
        val diagnoses = tableName(db, "Diagnoses")
        if (diagnoses != null) {
            db.rawQuery("SELECT id, dName FROM ${ident(diagnoses)} WHERE dName LIKE ? ORDER BY dName LIMIT 60", arrayOf(like)).use { c ->
                while (c.moveToNext()) out.getOrPut(c.getInt(0)) { LibraryDoc(c.getInt(0), cleanHtml(c.getString(1)), "") }
            }
        }
        out.values.toList()
    } ?: emptyList()

    /** True when the pack is a Lexi-style drug database (`chapter` + `document` + `field`). */
    fun isLexiDatabase(pack: PackInfo): Boolean = withDb(pack) { db ->
        tableName(db, "document") != null && tableName(db, "field") != null && tableName(db, "chapter") != null
    } ?: false

    /** Chapters with document counts, primary (biggest) list first. */
    fun drugChapters(pack: PackInfo): List<DrugChapter> = withDb(pack) { db ->
        val chapter = tableName(db, "chapter") ?: return@withDb emptyList<DrugChapter>()
        val out = mutableListOf<DrugChapter>()
        db.rawQuery(
            """
            SELECT c.id, c.title, (SELECT COUNT(*) FROM "document" d WHERE d.chapter_id = c.id)
            FROM ${ident(chapter)} c
            ORDER BY 3 DESC, c.id
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) out += DrugChapter(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(2))
        }
        out
    } ?: emptyList()

    /** The chapter holding the main drug list: the one with the most documents. */
    fun primaryDrugChapter(pack: PackInfo): DrugChapter? = drugChapters(pack).firstOrNull { it.docCount > 0 }

    /** Drugs in one chapter. `letter` null lists everything; '#' lists titles that don't start with a letter. */
    fun drugs(pack: PackInfo, chapterId: Int, letter: Char? = null): List<DrugEntry> = withDb(pack) { db ->
        val document = tableName(db, "document") ?: return@withDb emptyList<DrugEntry>()
        val out = mutableListOf<DrugEntry>()
        val letterArg = letter?.uppercaseChar()
        val sql = when {
            letterArg == null -> "SELECT id, title, chapter_id FROM ${ident(document)} WHERE chapter_id = ? ORDER BY title COLLATE NOCASE"
            letterArg == '#' -> "SELECT id, title, chapter_id FROM ${ident(document)} WHERE chapter_id = ? AND title NOT GLOB '[A-Za-z]*' ORDER BY title COLLATE NOCASE"
            else -> "SELECT id, title, chapter_id FROM ${ident(document)} WHERE chapter_id = ? AND (title LIKE ? OR title LIKE ?) ORDER BY title COLLATE NOCASE"
        }
        val args = when {
            letterArg == null || letterArg == '#' -> arrayOf(chapterId.toString())
            else -> arrayOf(chapterId.toString(), "$letterArg%", "${letterArg.lowercaseChar()}%")
        }
        db.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) out += DrugEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(2))
        }
        out
    } ?: emptyList()

    /** Searches drug titles and index terms across every chapter that holds documents. */
    fun searchDrugs(pack: PackInfo, query: String, limit: Int = 80): List<DrugEntry> = withDb(pack) { db ->
        val q = query.trim()
        if (q.length < 2) return@withDb emptyList<DrugEntry>()
        val document = tableName(db, "document") ?: return@withDb emptyList<DrugEntry>()
        val like = "%${q}%"
        val prefix = "${q}%"
        val out = mutableListOf<DrugEntry>()
        val indexItem = tableName(db, "indexitem")
        val link = tableName(db, "indexitem_document")
        if (indexItem != null && link != null) {
            val sql = """
                SELECT DISTINCT d.id, d.title, d.chapter_id
                FROM ${ident(document)} d
                LEFT JOIN ${ident(link)} l ON l.document_id = d.id
                LEFT JOIN ${ident(indexItem)} i ON i.id = l.indexitem_id
                WHERE d.title LIKE ? OR i.name LIKE ?
                ORDER BY CASE WHEN d.title LIKE ? THEN 0 ELSE 1 END, d.title COLLATE NOCASE
                LIMIT ?
            """.trimIndent()
            db.rawQuery(sql, arrayOf(like, like, prefix, limit.toString())).use { c ->
                while (c.moveToNext()) out += DrugEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(2))
            }
        } else {
            db.rawQuery(
                "SELECT id, title, chapter_id FROM ${ident(document)} WHERE title LIKE ? ORDER BY CASE WHEN title LIKE ? THEN 0 ELSE 1 END, title COLLATE NOCASE LIMIT ?",
                arrayOf(like, prefix, limit.toString()),
            ).use { c ->
                while (c.moveToNext()) out += DrugEntry(c.getInt(0), cleanHtml(c.getString(1)), c.getInt(2))
            }
        }
        out
    } ?: emptyList()

    /**
     * Reads one drug monograph. Lexi-Drugs keeps the whole monograph in one `fieldtype_id = 14`
     * row as a run of `<div id="…">` sections; other Lexi products store one row per section, so
     * both layouts are supported and labelled from `viewfield`.
     */
    fun drugMonograph(pack: PackInfo, docId: Int): DrugMonograph = withDbThrow(pack) { db ->
        val document = tableName(db, "document") ?: error("This pack doesn't contain a drug document table.")
        val field = tableName(db, "field") ?: error("This pack doesn't contain drug content fields.")
        var title = ""
        var chapterName = ""
        val chapter = tableName(db, "chapter")
        if (chapter != null) {
            db.rawQuery(
                "SELECT d.title, IFNULL(c.title, '') FROM ${ident(document)} d LEFT JOIN \"$chapter\" c ON c.id = d.chapter_id WHERE d.id = ? LIMIT 1",
                arrayOf(docId.toString()),
            ).use { c -> if (c.moveToFirst()) { title = cleanHtml(c.getString(0)); chapterName = cleanHtml(c.getString(1)) } }
        } else {
            db.rawQuery("SELECT title FROM ${ident(document)} WHERE id = ? LIMIT 1", arrayOf(docId.toString())).use { c ->
                if (c.moveToFirst()) title = cleanHtml(c.getString(0))
            }
        }
        val fields = mutableListOf<Pair<Int, String>>()
        db.rawQuery("SELECT fieldtype_id, content FROM ${ident(field)} WHERE document_id = ? ORDER BY fieldtype_id", arrayOf(docId.toString())).use { c ->
            while (c.moveToNext()) {
                val content = c.getString(1).orEmpty()
                if (content.isNotBlank()) fields += c.getInt(0) to content
            }
        }
        if (fields.isEmpty() && title.isBlank()) error("Monograph #$docId was not found in ${pack.title}.")
        val labels = viewFieldLabels(db)
        val labelsByType = viewFieldSequences(db)

        val whole = fields.firstOrNull { it.first == 14 && it.second.length > 2000 }
        val divSections = whole?.let { parseDivSections(it.second) }.orEmpty()
        val sections = mutableListOf<Pair<Int, DrugSection>>()
        if (divSections.size > 1) {
            divSections.forEachIndexed { index, (divId, html) ->
                val body = cleanHtml(html)
                if (body.isBlank()) return@forEachIndexed
                if (divId == "nam" && body.equals(title, ignoreCase = true)) return@forEachIndexed
                val label = drugFieldLabels[divId] ?: labelFor(divId)
                sections += (drugFieldSequence[divId] ?: (500 + index)) to DrugSection(label, body)
            }
        } else {
            fields.forEach { (typeId, raw) ->
                val body = cleanHtml(raw)
                if (body.isBlank()) return@forEach
                val divId = parseDivSections(raw).firstOrNull()?.first
                val label = labels[typeId].orEmpty().ifBlank {
                    divId?.let { drugFieldLabels[it] ?: labelFor(it) } ?: labelFor("field$typeId")
                }
                if (typeId == 14 && body.equals(title, ignoreCase = true)) return@forEach
                val order = labelsByType[typeId] ?: (divId?.let { drugFieldSequence[it] } ?: (500 + typeId))
                sections += order to DrugSection(label, body)
            }
        }
        if (sections.isEmpty()) return@withDbThrow DrugMonograph(docId, title, chapterName, emptyList())
        DrugMonograph(docId, title, chapterName, sections.sortedBy { it.first }.map { it.second })
    }

    private fun parseDivSections(html: String): List<Pair<String, String>> {
        val matches = divIdRx.findAll(html).toList()
        if (matches.isEmpty()) return listOf("content" to html)
        return matches.mapIndexed { i, m ->
            val start = m.range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else html.length
            m.groupValues[1] to html.substring(start, end)
        }
    }

    private fun labelFor(key: String): String {
        val cleaned = key.replace('-', ' ').replace('_', ' ').replace(Regex("(?i)list$"), "").trim()
        if (cleaned.isBlank()) return key
        return cleaned.split(' ').joinToString(" ") { word ->
            if (word.isEmpty()) word else word[0].uppercaseChar() + word.drop(1)
        }
    }

    private fun viewFieldSequences(db: SQLiteDatabase): Map<Int, Int> {
        val viewfield = tableName(db, "viewfield") ?: return emptyMap()
        val out = mutableMapOf<Int, Int>()
        runCatching {
            db.rawQuery("SELECT fieldtype_id, sequence FROM ${ident(viewfield)}", null).use { c ->
                while (c.moveToNext()) out.putIfAbsent(c.getInt(0), c.getInt(1))
            }
        }
        return out
    }

    private fun viewFieldLabels(db: SQLiteDatabase): Map<Int, String> {
        val viewfield = tableName(db, "viewfield") ?: return emptyMap()
        val out = mutableMapOf<Int, String>()
        runCatching {
            db.rawQuery("SELECT fieldtype_id, label FROM ${ident(viewfield)} ORDER BY sequence", null).use { c ->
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

    /** Quote a SQLite identifier from an untrusted schema (table/column name). */
    private fun ident(name: String): String = "\"" + name.replace("\u0000", "").replace("\"", "\"\"") + "\""

    private fun tableName(db: SQLiteDatabase, name: String): String? =
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND lower(name) = lower(?) LIMIT 1", arrayOf(name))
            .use { if (it.moveToFirst()) it.getString(0) else null }

    private fun columns(db: SQLiteDatabase, table: String): List<String> {
        val out = mutableListOf<String>()
        runCatching {
            db.rawQuery("PRAGMA table_info(${ident(table)})", null).use { c ->
                while (c.moveToNext()) c.getString(1)?.let { out += it }
            }
        }
        return out
    }

    private fun isFtsTable(db: SQLiteDatabase, table: String): Boolean = runCatching {
        db.rawQuery("SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ? LIMIT 1", arrayOf(table)).use { c ->
            if (c.moveToFirst()) c.getString(0).orEmpty().let { it.contains("VIRTUAL TABLE", true) && it.contains("USING fts", true) } else false
        }
    }.getOrDefault(false)

    /** MATCH query: every word as a prefix, so "diabet" finds "diabetes" while typing. */
    private fun ftsQuery(raw: String): String =
        raw.split(Regex("\\s+")).filter { it.isNotBlank() }.take(8)
            .joinToString(" AND ") { "\"" + it.replace("\"", "\"\"") + "\"*" }

    private fun PackInfo.databaseFile(): File? = store.databaseFile(this)

    /**
     * Opens the pack database, preferring a writable handle so SQLite can replay a shipped WAL
     * and fall back to read-only only when the file cannot be written. Failures are logged; they
     * used to be swallowed, which surfaced as an endless spinner with no clue why.
     */
    private fun openPackDb(file: File): SQLiteDatabase? {
        val writable = file.canWrite()
        val flags = if (writable) SQLiteDatabase.OPEN_READWRITE else SQLiteDatabase.OPEN_READONLY
        return try {
            SQLiteDatabase.openDatabase(file.path, null, flags)
        } catch (t: Throwable) {
            packW("Could not open db", "${file.name} flags=$flags: ${t.message}", t)
            if (!writable) return null
            try {
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
            } catch (t2: Throwable) {
                packE("Could not open db read-only", "${file.name}: ${t2.message}", t2)
                null
            }
        }
    }

    private inline fun <T> withDb(pack: PackInfo, block: (SQLiteDatabase) -> T): T? {
        val file = pack.databaseFile()
        if (file == null) {
            packW("db missing", "${pack.folderName} dbName=${pack.dbName}")
            return null
        }
        val db = openPackDb(file)
        if (db == null) {
            packW("db open failed", "${file.path} exists=${file.exists()} size=${file.length()}")
            return null
        }
        val started = android.os.SystemClock.elapsedRealtime()
        return try {
            block(db)
        } catch (ce: CancellationException) {
            // Never swallow coroutine cancellation: global search relies on it to stop scanning and
            // to clear its spinner in `finally`. Swallowing it here used to leave "Searching…" forever.
            throw ce
        } catch (t: Throwable) {
            // A pack with a different schema is normal (imported third-party packs); only log it at debug.
            if (t.message?.contains("no such table", true) == true) {
                packD("Query skipped (table missing)", "${file.name}: ${t.message}")
            } else {
                packW("Query failed", "${file.name}: ${t.message}", t)
            }
            null
        } finally {
            runCatching { db.close() }
            val took = android.os.SystemClock.elapsedRealtime() - started
            if (took >= 500) packI("Slow pack read", "${file.name}: $took ms")
        }
    }

    /** Like [withDb] but surfaces failures so the reader can show a real reason instead of "not found". */
    private inline fun <T> withDbThrow(pack: PackInfo, block: (SQLiteDatabase) -> T): T {
        val file = pack.databaseFile()
        if (file == null) {
            packW("db missing", "${pack.folderName} dbName=${pack.dbName}")
            error("This pack's database file is missing from this device.")
        }
        val db = openPackDb(file)
        if (db == null) {
            packW("db open failed", "${file.path} exists=${file.exists()} size=${file.length()}")
            error("This pack's database couldn't be opened.")
        }
        val started = android.os.SystemClock.elapsedRealtime()
        try {
            return block(db)
        } finally {
            runCatching { db.close() }
            val took = android.os.SystemClock.elapsedRealtime() - started
            if (took >= 500) packI("Slow pack read", "${file.name}: $took ms")
        }
    }
}

private fun SQLiteDatabase.count(table: String): Int =
    rawQuery("SELECT COUNT(*) FROM $table", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

private val divIdRx = Regex("(?i)<div\\b[^>]*\\bid\\s*=\\s*[\"']([A-Za-z0-9_-]+)[\"'][^>]*>")

/** Lexi-Drugs section labels, keyed by the `div id` used in the monograph HTML. */
private val drugFieldLabels: Map<String, String> = mapOf(
    "nam" to "Drug Name",
    "synlist" to "Synonyms",
    "geq" to "Generic Available (US)",
    "pro" to "Pronunciation",
    "ivd" to "Index Terms",
    "fbnlist" to "Brand Names: US",
    "canbnlist" to "Brand Names: Canada",
    "ubnlist" to "Brand Names: International",
    "prrlist" to "Pharmacologic Category",
    "spa" to "Special Alerts",
    "black-box-warn" to "ALERT: US Boxed Warning",
    "war" to "Warnings/Precautions",
    "add-pediatric-warn-info" to "Warnings: Additional Pediatric Considerations",
    "mst" to "Medication Safety Issues",
    "doa" to "Dosing: Adult",
    "doe" to "Dosing: Older Adult",
    "dop" to "Dosing: Pediatric",
    "dora" to "Dosing: Altered Kidney Function: Adult",
    "dorp" to "Dosing: Altered Kidney Function: Pediatric",
    "doha" to "Dosing: Hepatic Impairment: Adult",
    "dohp" to "Dosing: Hepatic Impairment: Pediatric",
    "doo" to "Dosing: Obesity: Adult",
    "dot" to "Dosing: Adjustment for Toxicity: Adult",
    "dosfc" to "Dosing: Chemotherapy Regimens",
    "drug-shortages" to "Drug Shortages",
    "use" to "Use: Labeled Indications",
    "off-label" to "Use: Off-Label: Adult",
    "use-lvl-evidence" to "Level of Evidence Definitions",
    "unsupported-uses-nested" to "Use: Unsupported: Adult",
    "uso" to "Use: Off-Label",
    "cpg" to "Clinical Practice Guidelines",
    "reg" to "Regimen",
    "regimen-use" to "Regimen Use",
    "coi" to "Contraindications",
    "aor" to "Administration: Oral",
    "aim" to "Administration: IM",
    "aiv" to "Administration: IV",
    "adi" to "Administration: Injectable Detail",
    "ain" to "Administration: Inhalation",
    "ato" to "Administration: Topical",
    "aot" to "Administration: Other",
    "asq" to "Administration: Subcutaneous",
    "aet" to "Administration: Endotracheal",
    "aedl" to "Administration: Epidural",
    "aia" to "Administration: Intra-arterial",
    "aic" to "Administration: Intracavernous",
    "aidrm" to "Administration: Intradermal",
    "ainl" to "Administration: Intranasal",
    "aio" to "Administration: Intraosseous",
    "ait" to "Administration: Intrathecal",
    "avg" to "Administration: Intravaginal",
    "avt" to "Administration: Intravitreal",
    "aoc" to "Administration: Ophthalmic",
    "aop" to "Administration: Otic",
    "arct" to "Administration: Rectal",
    "admp" to "Administration: Pediatric",
    "clob" to "Administration",
    "str" to "Preparation for Administration: Adult",
    "strp" to "Preparation for Administration: Pediatric",
    "rfs" to "Storage/Stability",
    "iv_compatibility" to "IV Compatibility",
    "foc" to "Dosage Forms: US",
    "foi" to "Dosage Forms Considerations",
    "dinfoc" to "Dosage Forms Considerations",
    "prod-avail" to "Product Availability",
    "uica" to "Usual Infusion Concentrations: Adult",
    "uicp" to "Usual Infusion Concentrations: Pediatric",
    "mop" to "Monitoring Parameters",
    "rer" to "Reference Range",
    "csi" to "Nursing Physical Assessment/Monitoring",
    "mpu" to "Drug Interactions: Metabolism/Transport Effects",
    "die" to "Drug Interactions: Avoid Concomitant Use",
    "sts" to "Drug Interactions: Increased Effect/Toxicity",
    "dde" to "Drug Interactions: Decreased Effect",
    "fee" to "Food Interactions",
    "cyt" to "Test Interactions",
    "genereqlist" to "Gene Testing Required",
    "generecmdlist" to "Gene Testing Recommended",
    "geneconsdrlist" to "Gene Testing May Be Considered",
    "goilist-ext" to "Genes of Interest",
    "adr" to "Adverse Reactions",
    "arsc" to "Adverse Reactions (Significant): Considerations",
    "pha" to "Mechanism of Action",
    "phk" to "Pharmacokinetics (Adult Data Unless Noted)",
    "phksp" to "Pharmacokinetics: Additional Considerations",
    "remcmp" to "REMS Components",
    "fc-rems" to "REMS Programs",
    "accres" to "Prescribing and Access Restrictions",
    "rep_considerations" to "Reproductive Considerations",
    "spg" to "Pregnancy Considerations",
    "cbr" to "Breastfeeding Considerations",
    "brc" to "Older Adult Considerations",
    "hazard" to "Hazardous Drugs Handling Considerations",
    "ves" to "Vesicant/Extravasation Risk",
    "vap" to "Allergy and Idiosyncratic Reactions",
    "meg" to "Medication Guide and/or Vaccine Information Statement (VIS)",
    "pai" to "Patient Counseling Points",
    "calclist" to "Calculations",
    "dud" to "Dental Use",
    "drv" to "Dental: Local Anesthetic/Vasoconstrictor Precautions",
    "dcf" to "Dental Health Professional Considerations",
    "edt" to "Dental: Effects on Dental Treatment",
    "eob" to "Dental: Effects on Bleeding",
    "dic" to "Dietary Considerations",
    "tia" to "Additional Information",
    "rftlist" to "Related Information",
    "thclist" to "Chemotherapy Regimens",
    "emp" to "Oncology: Emetic Potential",
    "lrvdt" to "Controlled Substance",
    "aptlist" to "Related Drugs",
    "fda-date" to "FDA Approval Date",
    "pri" to "Pricing",
    "internal-comment" to "Internal Comment",
    "sec_xr" to "Cross References",
)

/** Reading order of Lexi-Drugs sections; unknown ids fall after these. */
private val drugFieldSequence: Map<String, Int> = mapOf(
    "nam" to 0, "synlist" to 1, "pro" to 2, "fbnlist" to 3, "canbnlist" to 4, "prrlist" to 5,
    "drug-shortages" to 6, "spa" to 7, "black-box-warn" to 8, "use" to 9, "off-label" to 10,
    "use-lvl-evidence" to 11, "unsupported-uses-nested" to 12, "uso" to 13, "cpg" to 14,
    "doa" to 15, "doe" to 16, "dop" to 17, "dora" to 18, "dorp" to 19, "doha" to 20, "dohp" to 21,
    "doo" to 22, "dot" to 23, "dosfc" to 24, "coi" to 25, "war" to 26,
    "add-pediatric-warn-info" to 27, "mst" to 28, "remcmp" to 29, "fc-rems" to 30, "accres" to 31,
    "meg" to 32, "aor" to 33, "aim" to 34, "aiv" to 35, "adi" to 36, "ain" to 37, "ato" to 38,
    "aot" to 39, "asq" to 40, "aet" to 41, "aedl" to 42, "aia" to 43, "aic" to 44, "aidrm" to 45,
    "ainl" to 46, "aio" to 47, "ait" to 48, "avg" to 49, "avt" to 50, "aoc" to 51, "aop" to 52,
    "arct" to 53, "admp" to 54, "clob" to 55, "uica" to 56, "uicp" to 57, "str" to 58, "strp" to 59,
    "rfs" to 60, "iv_compatibility" to 61, "foc" to 62, "foi" to 63, "dinfoc" to 64,
    "prod-avail" to 65, "geq" to 66, "pha" to 67, "phk" to 68, "phksp" to 69, "mop" to 70,
    "csi" to 71, "rer" to 72, "mpu" to 73, "die" to 74, "sts" to 75, "dde" to 76, "fee" to 77,
    "cyt" to 78, "genereqlist" to 79, "generecmdlist" to 80, "geneconsdrlist" to 81,
    "goilist-ext" to 82, "adr" to 83, "arsc" to 84, "hazard" to 85, "ves" to 86, "pai" to 87,
    "emp" to 88, "dic" to 89, "rep_considerations" to 90, "spg" to 91, "cbr" to 92, "vap" to 93,
    "brc" to 94, "tia" to 95, "rftlist" to 96, "thclist" to 97, "calclist" to 98, "dud" to 99,
    "drv" to 100, "dcf" to 101, "edt" to 102, "eob" to 103, "reg" to 104, "regimen-use" to 105,
    "aptlist" to 106, "ubnlist" to 107, "fda-date" to 108, "lrvdt" to 109, "pri" to 110,
    "ivd" to 111, "internal-comment" to 200,
)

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
    // Titles and snippets usually carry no markup. Taking a short path for them keeps a 20 000-row
    // UpToDate table of contents fast: without it every name ran through thirty regex passes.
    if (raw.indexOf('<') < 0 && raw.indexOf('&') < 0) {
        return raw.lines()
            .joinToString("\n") { spaceRx.replace(it, " ").trim() }
            .let { blankLinesRx.replace(it, "\n\n") }
            .trim()
    }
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
