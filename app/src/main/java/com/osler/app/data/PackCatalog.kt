package com.osler.app.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a pack is for, derived from its manifest and (when blank) its database tables. */
enum class PackKind {
    QBank, Flashcards, Library, Other;

    val isBank: Boolean get() = this == QBank
    val isFlashcards: Boolean get() = this == Flashcards
    val isLibrary: Boolean get() = this == Library
}

/** Database-derived counts for one pack; expensive reads, cached per installed pack. */
data class PackCounts(val total: Int, val subjects: List<PackSubject>, val systems: List<PackSystem>)

/** One row of the installed-pack catalog, ready for the shelf and the question bank. */
data class CatalogRow(
    val pack: PackInfo,
    val kind: PackKind,
    val total: Int,
    val subjects: List<PackSubject>,
    val systems: List<PackSystem>,
    val done: Int,
    val correct: Int,
)

/**
 * Caches question/subject/system counts so opening the QBank never re-scans every database.
 * Entries are keyed by install folder and invalidated when the underlying db file changes.
 */
object PackCache {
    private val entries = HashMap<String, Pair<Long, PackCounts>>()

    fun counts(repo: PackRepository, pack: PackInfo, root: File): PackCounts {
        val signature = signature(pack, root)
        synchronized(entries) {
            entries[pack.folderName]?.takeIf { it.first == signature }?.let { return it.second }
        }
        val computed = PackCounts(
            total = repo.questionCount(pack),
            subjects = repo.subjects(pack),
            systems = repo.systems(pack),
        )
        synchronized(entries) { entries[pack.folderName] = signature to computed }
        return computed
    }

    fun clear() = synchronized(entries) { entries.clear() }

    private fun signature(pack: PackInfo, root: File): Long {
        val file = storeFile(pack, root)
        return (file?.lastModified() ?: 0L) * 31 + (file?.length() ?: 0L)
    }

    private fun storeFile(pack: PackInfo, root: File): File? {
        val dir = File(root, pack.folderName)
        pack.dbName.takeIf { it.isNotBlank() }?.let { name ->
            File(dir, name).takeIf { it.isFile }?.let { return it }
        }
        return dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".db", true) }
    }
}

/** Builds the shelf/QBank catalog in one pass, honouring disabled modules. */
object PackCatalog {
    fun rows(context: Context): List<CatalogRow> {
        val store = PackStore(context)
        val repo = PackRepository(context)
        val progress = ProgressStore(context)
        val disabled = ModuleStore(context).disabled()
        return store.installedPacks()
            .filter { it.folderName !in disabled }
            .map { pack -> rowOf(pack, repo, progress, store.root) }
    }

    /** One pack's catalog row, even when its module is switched off (used by its detail screen). */
    fun row(context: Context, folder: String): CatalogRow? {
        val store = PackStore(context)
        val repo = PackRepository(context)
        val progress = ProgressStore(context)
        val pack = store.find(folder) ?: return null
        return rowOf(pack, repo, progress, store.root)
    }

    private fun rowOf(pack: PackInfo, repo: PackRepository, progress: ProgressStore, root: File): CatalogRow {
        val kind = kindOf(pack, repo)
        // Question/subject/system tables only exist in QBank packs; skip those queries for
        // other pack kinds (they would fail and spam the log with "no such table").
        val counts = if (kind.isBank) PackCache.counts(repo, pack, root) else PackCounts(0, emptyList(), emptyList())
        return CatalogRow(
            pack = pack,
            kind = kind,
            total = counts.total,
            subjects = counts.subjects,
            systems = counts.systems,
            done = progress.answeredCount(pack.folderName),
            correct = progress.correctCount(pack.folderName),
        )
    }

    fun kindOf(pack: PackInfo, repo: PackRepository): PackKind {
        when (pack.type.lowercase()) {
            "qbank", "q-bank", "quiz", "mcq" -> return PackKind.QBank
            "flashcard", "flashcards", "cards" -> return PackKind.Flashcards
            "article", "library", "uptodate", "lexidocs", "visualdx", "notes" -> return PackKind.Library
        }
        val tables = repo.tables(pack).map { it.lowercase() }.toSet()
        return when {
            "docs" in tables || "toc" in tables -> PackKind.Library
            "questions" in tables -> if (pack.type.equals("flashcard", true)) PackKind.Flashcards else PackKind.QBank
            else -> PackKind.Other
        }
    }

    /** Warm the cache in the background so the first QBank open is instant. */
    suspend fun prewarm(context: Context) = withContext(Dispatchers.IO) {
        runCatching { rows(context) }
        runCatching { ModuleSearchIndexer.ensureIndexed(context) }
    }
}
