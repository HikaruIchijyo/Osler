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
)

/** Thrown by [PackStore.importZip] when the pack is already on this device and replacing wasn't requested. */
class AlreadyInstalledException(val pack: PackInfo) : Exception("${pack.title} is already installed")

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
            PackInfo(
                id = str("id", "resourceId") ?: dir.name,
                title = str("title", "displayName", "name") ?: dir.name,
                type = str("type") ?: "",
                version = str("version") ?: "",
                folderName = dir.name,
                installedAt = str("installed_at", "installedAt", "packagedAt") ?: "",
                dbName = dbName,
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
     * already installed it throws [AlreadyInstalledException] unless [replace] is true.
     */
    fun importZip(
        input: InputStream,
        replace: Boolean = false,
        totalBytes: Long = -1L,
        onProgress: (ImportProgress) -> Unit = {},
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
            val folder = sanitize(draft.id)
            if (folder.isBlank()) error("The pack has no id")
            emit("Checking pack", count, bytes, line = "Found ${draft.title} (${draft.type.ifBlank { "pack" }})")

            val target = File(root, folder)
            if (target.exists()) {
                // Same pack id already installed: say so instead of silently overwriting it.
                if (!replace) parse(target)?.let { throw AlreadyInstalledException(it) }
                emit("Replacing old copy", count, bytes, line = "Replacing existing install")
                target.deleteRecursively()
            }
            emit("Installing", count, bytes, line = "Moving into library…")
            // The archive was extracted next to the library, so a rename is instant; a copy of a
            // 3 GB UpToDate pack used to double the disk use and the wait.
            if (!source.renameTo(target)) copyTree(source, target)

            val installed = parse(target) ?: error("The pack couldn't be installed")
            val kind = installed.type.lowercase()
            val needsDb = kind in setOf("qbank", "q-bank", "quiz", "mcq", "flashcard", "flashcards", "cards") || kind.isBlank()
            val dbFile = databaseFile(installed)
            if (needsDb && dbFile == null) {
                target.deleteRecursively()
                error("The pack is missing its database file")
            }
            dbFile?.let { file ->
                emit("Checking pack", count, bytes, line = "Preparing the database…")
                normalizeDatabase(file)
            }
            PackCache.clear()
            val secs = (System.currentTimeMillis() - started) / 1000.0
            emit("Done", count, bytes, line = "Installed in ${"%.1f".format(Locale.US, secs)}s")
            return installed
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
        if (from.isDirectory) {
            to.mkdirs()
            from.listFiles().orEmpty().forEach { copyTree(it, File(to, it.name)) }
        } else {
            to.parentFile?.mkdirs()
            from.copyTo(to, overwrite = true)
        }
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
