package com.osler.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Builds/updates the offline module-content search index in OslerDb.
 * Code-only (no ML): normalized token index with field weights and specialty/tag prior.
 * Rebuilds per pack on install/update, removes on delete, and can lazily ensure installed packs.
 * All work runs on Dispatchers.IO to avoid ANR.
 */
object ModuleSearchIndexer {
    suspend fun ensureIndexed(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val db = OslerDb(app)
        val repo = PackRepository(app)
        val store = PackStore(app)
        val packs = runCatching { store.installedPacks() }.getOrDefault(emptyList())
        val installed = packs.map { it.folderName }.toSet()
        // Remove indexes for packs no longer installed.
        runCatching {
            for (folder in db.indexedPackFolders()) {
                if (folder.isNotBlank() && folder !in installed) runCatching { db.removeModuleSearch(folder) }
            }
        }
        for (pack in packs) {
            runCatching { indexPackIfNeeded(db, store, repo, pack, force) }
        }
    }

    suspend fun indexPack(context: Context, pack: PackInfo) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val db = OslerDb(app)
        val repo = PackRepository(app)
        val store = PackStore(app)
        runCatching { indexPackIfNeeded(db, store, repo, pack, force = true) }
    }

    suspend fun removePack(context: Context, folderName: String) = withContext(Dispatchers.IO) {
        runCatching { OslerDb(context.applicationContext).removeModuleSearch(folderName) }
    }

    private fun indexPackIfNeeded(db: OslerDb, store: PackStore, repo: PackRepository, pack: PackInfo, force: Boolean) {
        val dbFile = store.databaseFile(pack) ?: run {
            db.removeModuleSearch(pack.folderName)
            return
        }
        val marker = packMarker(pack, dbFile)
        if (!force && db.indexedPackMarker(pack.folderName) == marker) return
        val rows = buildRows(repo, pack, dbFile)
        db.replaceModuleSearch(pack.folderName, rows, marker)
    }

    private fun packMarker(pack: PackInfo, dbFile: File): String =
        listOf(pack.folderName, pack.version, pack.dbName, dbFile.length().toString(), dbFile.lastModified().toString()).joinToString("|")

    private fun buildRows(repo: PackRepository, pack: PackInfo, dbFile: File): List<OslerDb.ModuleSearchRow> {
        val kind = runCatching { PackCatalog.kindOf(pack, repo) }.getOrNull() ?: return emptyList()
        return when (kind) {
            PackKind.Flashcards, PackKind.QBank -> buildQuestionRows(repo, pack, kind)
            PackKind.Library -> buildLibraryRows(repo, pack, dbFile)
            PackKind.Other -> emptyList()
        }
    }

    private fun buildQuestionRows(repo: PackRepository, pack: PackInfo, kind: PackKind): List<OslerDb.ModuleSearchRow> {
        val rows = ArrayList<OslerDb.ModuleSearchRow>(256)
        val subjects = runCatching { repo.subjects(pack) }.getOrDefault(emptyList()).associateBy { it.id }
        val systems = runCatching { repo.systems(pack) }.getOrDefault(emptyList()).associateBy { it.id }
        val questions = runCatching { repo.questions(pack, limit = 0) }.getOrDefault(emptyList())
        for (q in questions) {
            val specialty = listOfNotNull(subjects[q.subjectId]?.name, systems[q.systemId]?.name)
                .filter { it.isNotBlank() }.joinToString(" ")
            val tags = listOfNotNull(subjects[q.subjectId]?.name, systems[q.systemId]?.name).joinToString(" ")
            val body = buildString {
                append(q.stem.take(800))
                if (q.options.isNotEmpty()) {
                    append(' ')
                    append(q.options.take(6).joinToString(" ") { it.take(120) })
                }
                if (q.explanation.isNotBlank()) {
                    append(' ')
                    append(q.explanation.take(400))
                }
            }
            rows += OslerDb.ModuleSearchRow(
                packFolder = pack.folderName,
                kind = if (kind == PackKind.Flashcards) "flashcard" else "question",
                itemId = q.id,
                title = q.title.ifBlank { q.stem.take(120) },
                body = body,
                tags = tags,
                specialty = specialty,
            )
            if (rows.size >= 5000) break
        }
        return rows
    }

    private fun buildLibraryRows(repo: PackRepository, pack: PackInfo, dbFile: File): List<OslerDb.ModuleSearchRow> {
        val rows = ArrayList<OslerDb.ModuleSearchRow>(256)
        val isLexi = runCatching { repo.isLexiDatabase(pack) }.getOrDefault(false)
        if (isLexi) {
            val chapters = runCatching { repo.drugChapters(pack) }.getOrDefault(emptyList())
            val chapterName = chapters.associate { it.id to it.title }
            // Index drug titles by scanning chapters.
            for (ch in chapters.take(200)) {
                val drugs = runCatching { repo.drugs(pack, ch.id) }.getOrDefault(emptyList())
                for (d in drugs.take(3000)) {
                    rows += OslerDb.ModuleSearchRow(
                        packFolder = pack.folderName,
                        kind = "drug",
                        itemId = d.id,
                        title = d.title,
                        body = d.title,
                        tags = ch.title,
                        specialty = chapterName[d.chapterId].orEmpty().ifBlank { ch.title },
                    )
                    if (rows.size >= 8000) break
                }
                if (rows.size >= 8000) break
            }
            if (rows.isEmpty()) {
                // Fallback: try searchDrugs with common letters? no, expensive. Use raw titles.
                rows += fallbackDrugRows(dbFile, pack)
            }
            return rows
        }

        // Library articles: index TOC/doc titles (fast, cross-pack). Deep body search remains
        // handled by the pack's own Search/FTS tables when available.
        rows += fallbackLibraryRows(dbFile, pack)
        return rows
    }

    private fun fallbackDrugRows(dbFile: File, pack: PackInfo): List<OslerDb.ModuleSearchRow> {
        val out = ArrayList<OslerDb.ModuleSearchRow>()
        runCatching {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val hasDoc = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND lower(name)='document' LIMIT 1", null).use { it.moveToFirst() }
                if (!hasDoc) return@use
                db.rawQuery("SELECT id, title, chapter_id FROM document ORDER BY id LIMIT 5000", null).use { c ->
                    while (c.moveToNext()) {
                        out += OslerDb.ModuleSearchRow(pack.folderName, "drug", c.getInt(0), c.getString(1).orEmpty(), c.getString(1).orEmpty(), "", pack.title)
                    }
                }
            }
        }
        return out
    }

    private fun fallbackLibraryRows(dbFile: File, pack: PackInfo): List<OslerDb.ModuleSearchRow> {
        val out = ArrayList<OslerDb.ModuleSearchRow>()
        runCatching {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(0).orEmpty()) }
                }
                val toc = tables.firstOrNull { it.equals("TOC", true) }
                if (toc != null) {
                    val cols = db.rawQuery("PRAGMA table_info(\"$toc\")", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(1).orEmpty().lowercase()) } }
                    val idCol = when { "docid" in cols -> "docId" ; "document_id" in cols -> "document_id" ; "id" in cols -> "id" else -> null }
                    val nameCol = when { "name" in cols -> "name" ; "title" in cols -> "title" else -> null }
                    if (idCol != null && nameCol != null) {
                        db.rawQuery("SELECT $idCol, $nameCol FROM \"$toc\" WHERE $idCol IS NOT NULL LIMIT 5000", null).use { c ->
                            while (c.moveToNext()) {
                                val id = c.getInt(0)
                                val name = c.getString(1).orEmpty()
                                if (id > 0 && name.isNotBlank()) out += OslerDb.ModuleSearchRow(pack.folderName, "library", id, name, name, "", pack.title)
                            }
                        }
                    }
                }
            }
        }
        return out
    }
}
