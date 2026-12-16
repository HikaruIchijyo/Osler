package com.osler.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A pack as installed on this device: an install folder plus its parsed `manifest.json`. */
data class PackInfo(
    val id: String,
    val title: String,
    val type: String,
    val version: String,
    val folderName: String,
    val installedAt: String,
    val dbName: String = "",
    val publisher: String = "",
    val source: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
) {
    /** Best-effort origin label so two same-family packs can be told apart. */
    fun sourceLabel(): String {
        publisher.takeIf { it.isNotBlank() }?.let { return it }
        source.takeIf { it.isNotBlank() }?.let { raw ->
            val host = runCatching { java.net.URI(raw).host }.getOrNull()?.removePrefix("www.")
            return host?.takeIf { it.isNotBlank() } ?: raw
        }
        tags.firstOrNull { it.startsWith("source:", ignoreCase = true) }?.substringAfter(':')?.takeIf { it.isNotBlank() }?.let { return it }
        tags.firstOrNull { it.isNotBlank() && !it.equals(id, true) && !it.equals(title, true) }?.let { return it }
        return ""
    }
}

/** Thrown by [PackStore.importZip] when the pack is already on this device and replacing wasn't requested. */
class AlreadyInstalledException(val pack: PackInfo) : Exception("${pack.title} is already installed")

/** Thrown when another pack with the same family/group exists (different id). */
class SameFamilyException(val incoming: PackInfo, val existing: List<PackInfo>) :
    Exception("A pack in the same group is already installed")

data class ImportProgress(
    val phase: String = "",
    val filesDone: Int = 0,
    val bytesDone: Long = 0L,
    val totalBytes: Long = -1L,
    val currentFile: String = "",
    val log: List<String> = emptyList(),
    val elapsedMs: Long = 0L,
)

/**
 * Real pack store. Packs live in their own folder under the app's files dir
 * (`/data/user/0/com.osler.app/files/packs/<folder>/manifest.json`); the app itself ships no
 * medical data. Discovery is a plain folder scan + manifest read, so an imported pack shows up here
 * without any app restart beyond the next scan.
 */
class PackStore(context: Context) {
    private val appContext = context.applicationContext
    val root: File = File(appContext.filesDir, "packs")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun installedPacks(): List<PackInfo> {
        val found = mutableListOf<PackInfo>()
        if (!root.isDirectory) return found
        root.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.forEach { dir ->
            parse(dir)?.let { found += it }
        }
        return found.sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    fun find(folderName: String): PackInfo? = installedPacks().firstOrNull { it.folderName == folderName }

    /** The pack's cover icon (icon.png shipped in many MingMing packs), if present. */
    fun iconFile(pack: PackInfo): File? {
        val dir = File(root, pack.folderName)
        if (!dir.isDirectory) return null
        val names = listOf("icon.png", "icon.jpg", "icon.jpeg", "icon.webp")
        for (n in names) File(dir, n).takeIf { it.isFile }?.let { return it }
        return dir.listFiles()?.firstOrNull { it.isFile && it.nameWithoutExtension.equals("icon", ignoreCase = true) }
    }

    /** The SQLite file that holds a pack's questions, if it shipped one. */
    fun databaseFile(pack: PackInfo): File? {
        val dir = File(root, pack.folderName)
        if (!dir.isDirectory) return null
        pack.dbName.takeIf { it.isNotBlank() }?.let { name ->
            File(dir, name).takeIf { it.isFile }?.let { return it }
        }
        return dir.listFiles()?.firstOrNull {
            it.isFile && (it.name.endsWith(".db", ignoreCase = true) || it.name.endsWith(".sqlite", ignoreCase = true))
        }
    }

    /** Reads a folder's manifest (if it has one) into [PackInfo]. */
    fun parse(dir: File): PackInfo? {
        val manifest = File(dir, "manifest.json")
        if (!manifest.isFile) return null
        return runCatching {
            val obj = json.parseToJsonElement(manifest.readText()).jsonObject
            fun str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
                obj[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            }
            val dbName = str("primaryDb", "db", "database")
                ?: obj["files"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.firstOrNull { it.endsWith(".db", ignoreCase = true) }
                ?: ""
            val tags = obj["tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) } ?: emptyList()
            PackInfo(
                id = str("id", "resourceId") ?: dir.name,
                title = str("title", "displayName", "name") ?: dir.name,
                type = str("type") ?: "",
                version = str("version") ?: "",
                folderName = dir.name,
                installedAt = str("installed_at", "installedAt", "packagedAt") ?: "",
                dbName = dbName,
                publisher = str("publisher", "author", "creator") ?: "",
                source = str("source", "url", "origin") ?: "",
                description = str("description", "subtitle") ?: "",
                tags = tags,
            )
        }.getOrNull()
    }

    /** Deletes an installed pack folder from the device. Returns true when something was removed. */
    fun delete(folderName: String): Boolean {
        val dir = File(root, folderName)
        if (!dir.exists() || !dir.canonicalPath.startsWith(root.canonicalPath)) return false
        return dir.deleteRecursively()
    }

    /**
     * Installs a pack from a zip stream. Handles zips whose entry names use Windows separators
     * (`folder\manifest.json`) and archives that wrap everything in one top-level folder.
     * Returns the installed pack, or throws with a message for the import screen. When the pack id is
     * already installed it throws [AlreadyInstalledException] unless [replace] or [installAsSeparateCopy] is true.
     */
    fun importZip(
        input: InputStream,
        replace: Boolean = false,
        totalBytes: Long = -1L,
        onProgress: (ImportProgress) -> Unit = {},
        installAsSeparateCopy: Boolean = false,
        allowSameFamily: Boolean = false,
    ): PackInfo {
        root.mkdirs()
        val started = System.currentTimeMillis()
        val log = ArrayList<String>(32)
        fun emit(phase: String, filesDone: Int, bytesDone: Long, currentFile: String = "", line: String? = null) {
            if (line != null) {
                val ts = ((System.currentTimeMillis() - started) / 1000).toString() + "s"
                log += "[$ts] $line"
            }
            onProgress(
                ImportProgress(
                    phase = phase,
                    filesDone = filesDone,
                    bytesDone = bytesDone,
                    totalBytes = totalBytes,
                    currentFile = currentFile,
                    log = log.toList(),
                    elapsedMs = System.currentTimeMillis() - started,
                )
            )
        }

        val temp = File(root, ".incoming-${System.currentTimeMillis()}")
        if (!temp.mkdirs()) error("Could not create a temporary folder")
        try {
            emit("Reading archive", 0, 0L, line = "Opened archive")
            var count = 0
            var bytes = 0L
            val buffer = ByteArray(64 * 1024)
            ZipInputStream(BufferedInputStream(input, 1 shl 16)).use { zin ->
                var entry = zin.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/')
                    val parts = name.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
                    if (!entry.isDirectory && parts.isNotEmpty()) {
                        val target = File(temp, parts.joinToString("/"))
                        if (!target.canonicalPath.startsWith(temp.canonicalPath + File.separator)) {
                            error("The pack contains an unsafe file path")
                        }
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val n = zin.read(buffer)
                                if (n <= 0) break
                                out.write(buffer, 0, n)
                                bytes += n
                            }
                        }
                        count++
                        if (count == 1 || count % 100 == 0) {
                            emit("Extracting files", count, bytes, parts.last(), if (count == 1) "Extracting files…" else null)
                        } else if (count % 25 == 0) {
                            emit("Extracting files", count, bytes, parts.last())
                        }
                    }
                    zin.closeEntry()
                    entry = zin.nextEntry
                }
            }
            if (count == 0) error("That file is empty")
            emit("Extracting files", count, bytes, line = "Extracted $count files (${formatBytes(bytes)})")

            val source = findManifestDir(temp) ?: error("No manifest.json found — is this an Osler pack?")
            val draft = parse(source) ?: error("The pack's manifest.json couldn't be read")
            val baseFolder = sanitize(draft.id)
            if (baseFolder.isBlank()) error("The pack has no id")
            emit("Checking pack", count, bytes, line = "Found ${draft.title} (${draft.type.ifBlank { "pack" }})")

            val idTarget = File(root, baseFolder)
            val existingSameId = if (idTarget.exists()) parse(idTarget) else null
            val targetFolder = when {
                existingSameId != null && installAsSeparateCopy -> uniqueFolder(baseFolder)
                else -> baseFolder
            }
            val target = File(root, targetFolder)

            if (existingSameId != null && !replace && !installAsSeparateCopy) {
                throw AlreadyInstalledException(existingSameId)
            }

            if (!allowSameFamily && existingSameId == null) {
                val sameFamily = installedPacks().filter { p ->
                    p.folderName != targetFolder &&
                        p.type.equals(draft.type, ignoreCase = true) &&
                        familyKey(p.title, p.id) == familyKey(draft.title, draft.id)
                }
                if (sameFamily.isNotEmpty()) throw SameFamilyException(draft.copy(folderName = targetFolder), sameFamily)
            }

            // Validate the staged pack before touching an existing install.
            validateStagedPack(draft, source)
            if (installAsSeparateCopy) {
                emit("Installing separate copy", count, bytes, line = "Installing as a separate copy (${target.name})")
            }

            if (target.exists() && replace) {
                val backup = File(root, ".backup-$baseFolder-${System.currentTimeMillis()}")
                emit("Replacing old copy", count, bytes, line = "Backing up existing install")
                if (!target.renameTo(backup)) {
                    val backupTmp = File(root, ".backup-tmp-$baseFolder-${System.currentTimeMillis()}")
                    runCatching { backupTmp.deleteRecursively() }
                    runCatching { backup.deleteRecursively() }
                    try {
                        copyTree(target, backupTmp)
                        val backupManifest = File(backupTmp, "manifest.json")
                        if (!backupManifest.isFile) error("Backup verification failed")
                        if (!backupTmp.renameTo(backup)) {
                            copyTree(backupTmp, backup)
                            backupTmp.deleteRecursively()
                        } else {
                            backupTmp.deleteRecursively()
                        }
                        val verified = File(backup, "manifest.json").isFile
                        if (!verified) error("Backup verification failed")
                    } catch (e: Exception) {
                        runCatching { backupTmp.deleteRecursively() }
                        runCatching { if (!backup.exists() || !File(backup, "manifest.json").isFile) backup.deleteRecursively() }
                        emit("Error", count, bytes, line = "Could not back up the existing pack: ${e.message ?: "backup failed"}")
                        throw IllegalStateException("Could not safely back up the existing pack; original was left untouched.", e)
                    }
                    // Only delete the original after a verified backup exists.
                    if (!target.deleteRecursively()) {
                        emit("Error", count, bytes, line = "Could not remove the existing pack after backup")
                        throw IllegalStateException("Could not remove the existing pack after backup; original was left untouched.")
                    }
                }
                try {
                    emit("Installing", count, bytes, line = "Installing verified pack…")
                    installStaged(source, target)
                    val installed = parse(target) ?: error("The pack couldn't be installed")
                    postInstallNormalize(installed, target, count, bytes, ::emit)
                    if (!backup.deleteRecursively()) {
                        // Non-fatal: the new pack is installed and verified.
                        Log.w("OslerPack", "Could not delete backup ${backup.name}")
                    }
                    PackCache.clear()
                    val secs = (System.currentTimeMillis() - started) / 1000.0
                    emit("Done", count, bytes, line = "Installed in ${"%.1f".format(Locale.US, secs)}s")
                    return installed
                } catch (e: Exception) {
                    runCatching { target.deleteRecursively() }
                    var restored = false
                    if (backup.exists()) {
                        restored = backup.renameTo(target)
                        if (!restored) {
                            restored = runCatching {
                                copyTree(backup, target)
                                File(target, "manifest.json").isFile
                            }.getOrDefault(false)
                        }
                    }
                    if (restored) {
                        runCatching { backup.deleteRecursively() }
                        emit("Error", count, bytes, line = "Import failed; restored the previous pack: ${e.message ?: "import failed"}")
                        throw e
                    } else {
                        emit("Error", count, bytes, line = "Import failed and the previous pack could not be restored automatically. Backup kept at ${backup.name}.")
                        throw IllegalStateException("Import failed and the previous pack could not be restored automatically. Backup kept at ${backup.name}.", e)
                    }
                }
            } else {
                if (target.exists()) {
                    // Separate-copy name collision is extremely unlikely, but be safe.
                    target.deleteRecursively()
                }
                emit("Installing", count, bytes, line = "Moving into library…")
                installStaged(source, target)
                val installed = parse(target) ?: error("The pack couldn't be installed")
                try {
                    postInstallNormalize(installed, target, count, bytes, ::emit)
                } catch (e: Exception) {
                    runCatching { target.deleteRecursively() }
                    throw e
                }
                PackCache.clear()
                val secs = (System.currentTimeMillis() - started) / 1000.0
                emit("Done", count, bytes, line = "Installed in ${"%.1f".format(Locale.US, secs)}s")
                return installed
            }
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun findManifestDir(dir: File): File? {
        if (File(dir, "manifest.json").isFile) return dir
        val children = dir.listFiles()?.filter { it.isDirectory } ?: return null
        children.firstOrNull { File(it, "manifest.json").isFile }?.let { return it }
        return children.firstNotNullOfOrNull { findManifestDir(it) }
    }

    private fun copyTree(from: File, to: File) {
        val rootPath = root.canonicalPath + File.separator
        fun safeCopy(src: File, dst: File) {
            val dstPath = dst.canonicalPath
            if (dstPath != root.canonicalPath && !dstPath.startsWith(rootPath)) {
                error("Refusing to write outside packs dir")
            }
            if (src.isDirectory) {
                if (!dst.mkdirs() && !dst.isDirectory) error("Could not create ${dst.name}")
                src.listFiles().orEmpty().forEach { child -> safeCopy(child, File(dst, child.name)) }
            } else {
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
            }
        }
        safeCopy(from, to)
    }

    private fun installStaged(source: File, target: File) {
        if (!source.renameTo(target)) copyTree(source, target)
    }

    private fun validateStagedPack(draft: PackInfo, source: File) {
        val kind = draft.type.lowercase()
        val needsDb = kind in setOf("qbank", "q-bank", "quiz", "mcq", "flashcard", "flashcards", "cards") || kind.isBlank()
        if (needsDb) {
            val hasDb = source.listFiles().orEmpty().any {
                it.isFile && (it.name.endsWith(".db", true) || it.name.endsWith(".sqlite", true))
            } || draft.dbName.isNotBlank() && File(source, draft.dbName).isFile
            if (!hasDb) error("The pack is missing its database file")
        }
    }

    private fun postInstallNormalize(
        installed: PackInfo,
        target: File,
        count: Int,
        bytes: Long,
        emit: (String, Int, Long, String, String?) -> Unit,
    ) {
        val kind = installed.type.lowercase()
        val needsDb = kind in setOf("qbank", "q-bank", "quiz", "mcq", "flashcard", "flashcards", "cards") || kind.isBlank()
        val dbFile = databaseFile(installed)
        if (needsDb && dbFile == null) {
            runCatching { target.deleteRecursively() }
            error("The pack is missing its database file")
        }
        dbFile?.let { file ->
            emit("Checking pack", count, bytes, "", "Preparing the database…")
            normalizeDatabase(file)
        }
    }

    /** Stable key for "same parent/group" detection (title acronym, else normalized title/id). */
    private fun familyKey(title: String, id: String): String {
        val t = title.trim().ifBlank { id }
        val first = t.split(Regex("[\\s_:\\-–—]+")).firstOrNull { it.isNotBlank() } ?: t
        val acronym = first.length in 2..6 && first.all { it.isUpperCase() || it.isDigit() }
        val key = if (acronym) first.uppercase(Locale.ROOT) else t.lowercase(Locale.ROOT)
        return key.trim()
    }

    private fun uniqueFolder(base: String): String {
        var n = 2
        var candidate = "${base}__${System.currentTimeMillis().toString(36)}"
        while (File(root, candidate).exists()) {
            candidate = "${base}__${System.currentTimeMillis().toString(36)}_$n"
            n++
        }
        return candidate
    }

    /**
     * Leaves the pack database in a plain, self-contained state. Packs exported from another phone
     * can ship a stale `-wal`/`-shm`; checkpointing the WAL and switching to `journal_mode=DELETE`
     * means every later open sees all rows, even a read-only one.
     */
    private fun normalizeDatabase(file: File) {
        runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                runCatching { db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() } }
                runCatching { db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() } }
            }
        }.onFailure { Log.w("OslerPack", "Could not normalize ${file.name}: ${it.message}", it) }
        runCatching { File(file.path + "-wal").delete() }
        runCatching { File(file.path + "-shm").delete() }
    }

    private fun sanitize(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_').take(64)

    /** True when a zip looks like an Osler pack, used for a quick pre-check before reading. */
    fun looksLikePack(fileName: String): Boolean =
        fileName.endsWith(".zip", true) || fileName.endsWith(".osler", true)
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
