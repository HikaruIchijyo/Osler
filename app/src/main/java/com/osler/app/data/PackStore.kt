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
        cleanupStaleTemps()
        root.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.forEach { dir ->
            parse(dir)?.let { found += it }
        }
        return found.sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    /** Removes abandoned temp dirs left by a crashed/killed import. Never touches real packs. */
    private fun cleanupStaleTemps(maxAgeMs: Long = 60 * 60 * 1000L) {
        val now = System.currentTimeMillis()
        root.listFiles()?.forEach { f ->
            val name = f.name
            val stale = name.startsWith(".incoming-") || name.startsWith(".backup-tmp-")
            if (stale && f.isDirectory && now - f.lastModified() > maxAgeMs) {
                runCatching { f.deleteRecursively() }
            }
        }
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

    private fun containedFile(dir: File, name: String): File? {
        val candidate = File(dir, name)
        val rootPath = dir.canonicalPath
        val path = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (path == rootPath || !path.startsWith(rootPath + File.separator)) return null
        return candidate.takeIf { it.isFile }
    }

    /** The SQLite file that holds a pack's questions, if it shipped one. */
    fun databaseFile(pack: PackInfo): File? {
        val dir = File(root, pack.folderName)
        if (!dir.isDirectory) return null
        pack.dbName.takeIf { it.isNotBlank() }?.let { name ->
            containedFile(dir, name)?.let { return it }
        }
        return dir.listFiles()?.firstOrNull {
            it.isFile && !it.name.startsWith('.') &&
                (it.name.endsWith(".db", ignoreCase = true) || it.name.endsWith(".sqlite", ignoreCase = true))
        }?.takeIf { runCatching { it.canonicalPath.startsWith(dir.canonicalPath + File.separator) }.getOrDefault(false) }
    }

    /** Reads a folder's manifest (if it has one) into [PackInfo]. */
    fun parse(dir: File): PackInfo? {
        val manifest = File(dir, "manifest.json")
        if (!manifest.isFile) return null
        return runCatching {
            if (manifest.length() > 2L * 1024 * 1024) return null
            val obj = json.parseToJsonElement(manifest.readText()).jsonObject
            fun str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
                obj[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            }
            val dbName = str("primaryDb", "db", "database")
                ?: obj["files"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.firstOrNull { it.endsWith(".db", ignoreCase = true) || it.endsWith(".sqlite", ignoreCase = true) }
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

    /**
     * Exports an installed pack as a zip in cache/shared. [mingmingStyle] keeps the pack's full
     * MingMing manifest (reader/appearance/files/…) and normalizes only the fields MingMing's
     * validator checks, so nothing in the schema is lost; otherwise the manifest is Osler's
     * superset (id/resourceId, title/displayName, etc.).
     * The DB/content files are copied unchanged either way.
     */
    fun exportZip(pack: PackInfo, mingmingStyle: Boolean = false): File {
        val dir = File(root, pack.folderName)
        val rootPath = root.canonicalPath
        val dirPath = runCatching { dir.canonicalPath }.getOrNull() ?: error("Pack folder missing")
        if (!dir.isDirectory || !dirPath.startsWith(rootPath + File.separator)) error("Pack folder missing")
        val outDir = File(appContext.cacheDir, "shared/exports").apply { mkdirs() }
        val folder = sanitize(pack.id.ifBlank { pack.folderName }).ifBlank { "pack" }
        val out = File(outDir, folder + if (mingmingStyle) "-mingming.zip" else "-osler-export.zip")
        if (out.exists()) out.delete()
        val manifestObj = runCatching {
            json.parseToJsonElement(File(dir, "manifest.json").readText()).jsonObject.toMutableMap()
        }.getOrElse { mutableMapOf() }
        val db = databaseFile(pack)?.name ?: pack.dbName
        val files = dir.listFiles()?.filter { it.isFile && !it.name.startsWith('.') && it.name != "manifest.json" }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) } ?: emptyList()
        fun putStr(key: String, value: String) { if (value.isNotBlank()) manifestObj[key] = kotlinx.serialization.json.JsonPrimitive(value) }
        fun putInt(key: String, value: Long) { if (value > 0) manifestObj[key] = kotlinx.serialization.json.JsonPrimitive(value) }
        fun existingStr(key: String): String =
            (manifestObj[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim().orEmpty()
        // MingMing's manifest validator is strict: type/adapter come from a fixed
        // vocabulary, publisher/displayName must be non-blank, tags must be a
        // non-empty array, sizeBytes a number, and manifestVersion an integer.
        // Write those canonical shapes so an Osler export imports in MingMing.
        val mmType = when (pack.type.lowercase()) {
            "library", "pdf", "epub", "book" -> "library"
            "flashcard", "flashcards" -> "flashcard"
            else -> "qbank"
        }
        val mmAdapter = when (mmType) {
            "library" -> "article"
            "flashcard" -> "flashcard"
            else -> "qbank"
        }
        val fileNames = files.map { it.name }
        val totalBytes = files.sumOf { it.length() }
        val tags = pack.tags.filter { it.isNotBlank() }.ifEmpty { listOf(mmType) }
        val publisher = pack.publisher.ifBlank { pack.source.ifBlank { "Osler" } }
        val version = pack.version.ifBlank { "1.0" }
        val packagedAt = existingStr("packagedAt").ifBlank { pack.installedAt.ifBlank { "1" } }
        // primaryDb must name a real file in the zip: MingMing rejects a manifest that points
        // at a missing DB, and a blank one makes the imported bank show no questions.
        val primaryDb = db.takeIf { it.isNotBlank() && it in fileNames }
        if (mingmingStyle && primaryDb == null) {
            error("This pack has no database file, so it can't be saved in Mingming style.")
        }
        if (mingmingStyle) {
            // MingMing's own schema: preserve the whole source manifest, then normalize only
            // what its validator requires. Clearing it used to drop reader/appearance/files.
            manifestObj["manifestVersion"] = kotlinx.serialization.json.JsonPrimitive(1)
            manifestObj["resourceId"] = kotlinx.serialization.json.JsonPrimitive(folder)
            manifestObj["displayName"] = kotlinx.serialization.json.JsonPrimitive(pack.title.ifBlank { folder })
            manifestObj["type"] = kotlinx.serialization.json.JsonPrimitive(mmType)
            manifestObj["publisher"] = kotlinx.serialization.json.JsonPrimitive(publisher)
            manifestObj["adapter"] = kotlinx.serialization.json.JsonPrimitive(mmAdapter)
            manifestObj["version"] = kotlinx.serialization.json.JsonPrimitive(version)
            manifestObj["packagedAt"] = kotlinx.serialization.json.JsonPrimitive(packagedAt)
            manifestObj["sizeBytes"] = kotlinx.serialization.json.JsonPrimitive(totalBytes)
            manifestObj["tags"] = kotlinx.serialization.json.JsonArray(tags.map { kotlinx.serialization.json.JsonPrimitive(it) })
            manifestObj["primaryDb"] = kotlinx.serialization.json.JsonPrimitive(primaryDb!!)
            manifestObj["files"] = kotlinx.serialization.json.JsonArray(fileNames.map { kotlinx.serialization.json.JsonPrimitive(it) })
            // appearance and reader.capabilities are fixed vocabularies in MingMing: unknown
            // values stop the import. Keep every valid entry, drop only what it cannot read.
            val appearance = (manifestObj["appearance"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            if (appearance != null && appearance !in setOf("mingming", "nbme", "amboss")) manifestObj.remove("appearance")
            val readerBlock = manifestObj["reader"] as? kotlinx.serialization.json.JsonObject
            if (readerBlock != null) {
                val capabilities = readerBlock["capabilities"] as? kotlinx.serialization.json.JsonArray
                if (capabilities != null) {
                    val known = setOf(
                        "app-action-links", "external-graphics", "html-normalization", "embedded-shell",
                        "toc-drilldown", "external-redirect-unwrap", "data-original-src",
                        "reference-recommendations", "learning-card-recommendations",
                    )
                    val keep = capabilities.filter {
                        (it as? kotlinx.serialization.json.JsonPrimitive)?.content in known
                    }
                    manifestObj["reader"] = kotlinx.serialization.json.JsonObject(readerBlock.toMutableMap().apply {
                        put("capabilities", kotlinx.serialization.json.JsonArray(keep))
                    })
                }
            }
            if (pack.description.isNotBlank()) manifestObj["description"] = kotlinx.serialization.json.JsonPrimitive(pack.description)
            if (pack.source.isNotBlank()) manifestObj["source"] = kotlinx.serialization.json.JsonPrimitive(pack.source)
        } else {
            putStr("id", pack.id)
            putStr("resourceId", folder)
            putStr("title", pack.title)
            putStr("displayName", pack.title.ifBlank { pack.id })
            putStr("name", pack.title)
            putStr("type", mmType)
            putStr("version", version)
            if (primaryDb != null) putStr("primaryDb", primaryDb)
            putStr("db", db)
            putStr("database", db)
            putStr("publisher", publisher)
            putStr("source", pack.source)
            putStr("description", pack.description)
            putStr("packagedAt", packagedAt)
            if (!manifestObj.containsKey("installed_at")) putStr("installed_at", pack.installedAt)
            // MUST be a JSON number — a string "1" fails MingMing's schema check.
            manifestObj["manifestVersion"] = kotlinx.serialization.json.JsonPrimitive(1)
            manifestObj["adapter"] = kotlinx.serialization.json.JsonPrimitive(mmAdapter)
            manifestObj["files"] = kotlinx.serialization.json.JsonArray((fileNames).map { kotlinx.serialization.json.JsonPrimitive(it) })
            manifestObj["sizeBytes"] = kotlinx.serialization.json.JsonPrimitive(totalBytes)
            manifestObj["tags"] = kotlinx.serialization.json.JsonArray(tags.map { kotlinx.serialization.json.JsonPrimitive(it) })
        }

        java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(FileOutputStream(out))).use { zos ->
            fun entry(name: String, bytes: ByteArray) {
                val e = java.util.zip.ZipEntry("$folder/$name")
                e.time = 0L
                zos.putNextEntry(e)
                zos.write(bytes)
                zos.closeEntry()
            }
            entry("manifest.json", json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), kotlinx.serialization.json.JsonObject(manifestObj)).toByteArray(Charsets.UTF_8))
            files.forEach { file ->
                val path = runCatching { file.canonicalPath }.getOrNull() ?: return@forEach
                if (!path.startsWith(dirPath + File.separator)) return@forEach
                if (isSymlink(file)) return@forEach
                val e = java.util.zip.ZipEntry("$folder/${file.name}")
                e.time = 0L
                zos.putNextEntry(e)
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        AppLog.i("PackStore", "Exported pack", "id=${pack.id} file=${out.name} bytes=${out.length()}")
        return out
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
            // Bound extraction to prevent zip bombs / resource exhaustion from untrusted packs.
            val maxEntries = 5_000
            val maxEntryBytes = 100L * 1024 * 1024
            val maxTotalBytes = 200L * 1024 * 1024
            val buffer = ByteArray(64 * 1024)
            ZipInputStream(BufferedInputStream(input, 1 shl 16)).use { zin ->
                var entry = zin.nextEntry
                while (entry != null) {
                    val rawName = entry.name.orEmpty()
                    if ('\u0000' in rawName || rawName.startsWith("/") || rawName.startsWith("\\" ) || Regex("^[A-Za-z]:").containsMatchIn(rawName)) {
                        error("The pack contains an unsafe file path")
                    }
                    val name = rawName.replace('\\', '/')
                    val parts = name.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
                    if (!entry.isDirectory && parts.isNotEmpty()) {
                        if (count >= maxEntries) error("The pack contains too many files")
                        if (entry.size > maxEntryBytes) error("The pack contains a file that is too large")
                        val target = File(temp, parts.joinToString("/"))
                        if (!target.canonicalPath.startsWith(temp.canonicalPath + File.separator)) {
                            error("The pack contains an unsafe file path")
                        }
                        target.parentFile?.mkdirs()
                        // ZIP-2: `entry.size` comes from the archive header and can lie (or be
                        // -1 for streamed zips). Count the bytes actually read so the per-file
                        // cap is enforced on real data, not on an attacker-controlled claim.
                        var entryBytes = 0L
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val n = zin.read(buffer)
                                if (n <= 0) break
                                entryBytes += n
                                if (entryBytes > maxEntryBytes) error("The pack contains a file that is too large")
                                out.write(buffer, 0, n)
                                bytes += n
                                if (bytes > maxTotalBytes) error("The pack is too large to import")
                            }
                        }
                        val compressed = entry.compressedSize
                        if (compressed > 0 && entryBytes > compressed * 200L) {
                            error("The pack's compression ratio is unsafe")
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

            // Validate staged content before prompting for conflict choices.
            validateStagedPack(draft, source)

            if (existingSameId != null && !replace && !installAsSeparateCopy) {
                AppLog.w("PackStore", "Same ID conflict", "incoming=${draft.id} '${draft.title}' existing=${existingSameId.folderName} '${existingSameId.title}' v=${existingSameId.version}")
                throw AlreadyInstalledException(existingSameId)
            }

            if (!allowSameFamily && existingSameId == null) {
                val incomingKey = familyKey(draft.title, draft.id, draft.folderName, draft.tags)
                val sameFamily = installedPacks().filter { p ->
                    p.folderName != targetFolder &&
                        p.type.equals(draft.type, ignoreCase = true) &&
                        familyKey(p.title, p.id, p.folderName, p.tags) == incomingKey
                }
                if (sameFamily.isNotEmpty()) {
                    AppLog.w("PackStore", "Same family conflict", "incoming=${draft.id} '${draft.title}' key=$incomingKey existing=${sameFamily.joinToString { it.id + ":" + it.folderName }}")
                    throw SameFamilyException(draft.copy(folderName = targetFolder), sameFamily)
                }
            }
            AppLog.i("PackStore", "Import validated", "id=${draft.id} title='${draft.title}' target=${target.name} replace=$replace separate=$installAsSeparateCopy allowSameFamily=$allowSameFamily")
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
        val srcRoot = from.canonicalPath
        fun safeCopy(src: File, dst: File) {
            val srcPath = runCatching { src.canonicalPath }.getOrNull() ?: error("Could not read ${src.name}")
            if (srcPath != srcRoot && !srcPath.startsWith(srcRoot + File.separator)) {
                error("Refusing to read outside source dir")
            }
            if (isSymlink(src)) {
                AppLog.w("PackStore", "Skipping symlink during copy", src.name)
                return
            }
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
            val stagedDb = stagedDatabaseFile(draft, source)
                ?: error("The pack is missing its database file")
            // Remove shipped WAL/SHM sidecars before validation so we can open read-only and
            // don't trust untrusted sidecar files.
            val srcRoot = runCatching { source.canonicalPath }.getOrNull()
            fun deleteSidecar(suffix: String) {
                val f = File(stagedDb.path + suffix)
                val p = runCatching { f.canonicalPath }.getOrNull() ?: return
                if (srcRoot != null && p.startsWith(srcRoot + File.separator)) runCatching { if (f.exists()) f.delete() }
            }
            deleteSidecar("-wal")
            deleteSidecar("-shm")
            // ZIP-5: proving a file exists is not enough. A truncated or non-SQLite file must be
            // rejected here, before an old working install is backed up and replaced — otherwise
            // a bad pack silently destroys a good one and its backup is deleted as "successful".
            val readable = runCatching {
                SQLiteDatabase.openDatabase(stagedDb.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    db.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst() }
                    // Bounded integrity check: read first row only (full check can be slow on big DBs).
                    db.rawQuery("PRAGMA quick_check(1)", null).use { c ->
                        val ok = c.moveToFirst() && c.getString(0).equals("ok", ignoreCase = true)
                        if (!ok) error("integrity")
                    }
                }
                true
            }.getOrDefault(false)
            if (!readable) error("The pack's database is corrupt or unreadable")
        }
    }

    /** Locates the staged pack's DB with the same containment rules as [databaseFile]. */
    private fun stagedDatabaseFile(draft: PackInfo, source: File): File? =
        draft.dbName.takeIf { it.isNotBlank() }?.let { containedFile(source, it) }
            ?: source.listFiles().orEmpty().firstOrNull {
                it.isFile && !it.name.startsWith('.') &&
                    runCatching { it.canonicalPath.startsWith(source.canonicalPath + File.separator) }.getOrDefault(false) &&
                    (it.name.endsWith(".db", true) || it.name.endsWith(".sqlite", true))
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

    /** Stable key for "same parent/group" detection (known exam token, acronym, else normalized title/id). */
    private fun familyKey(title: String, id: String, folderName: String = "", tags: List<String> = emptyList()): String {
        val t = title.trim().ifBlank { id.ifBlank { folderName } }
        val hay = listOf(t, id, folderName, tags.joinToString(" ")).joinToString(" ")
        val tokens = hay.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotBlank() }
        val knownSet = setOf("FCPS","MBBS","MD","MS","USMLE","PLAB","NLE","MDCAT","MRCP","MRCS","DOH","DHA","MOH","SMLE","FCPS1","FCPS2","IMM","MRCOG","MRCPCH")
        val known = tokens.firstOrNull { it.uppercase(Locale.ROOT) in knownSet }
            ?: Regex("(?i)(FCPS|USMLE|PLAB|MDCAT|MRCP|MRCS|NLE|SMLE|DOH|DHA|MOH|MBBS|MRCOG|MRCPCH)").find(hay)?.value?.uppercase(Locale.ROOT)
        val first = t.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotBlank() }.firstOrNull() ?: t
        val acronym = first.length in 2..8 && first.any { it.isLetter() } && first.all { it.isUpperCase() || it.isDigit() }
        val key = when {
            known != null -> known.uppercase(Locale.ROOT)
            acronym -> first.uppercase(Locale.ROOT)
            else -> t.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
        }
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
        val path = runCatching { file.canonicalPath }.getOrNull() ?: return
        val rootPath = root.canonicalPath
        if (path == rootPath || !path.startsWith(rootPath + File.separator)) {
            AppLog.w("PackStore", "Refused DB normalize outside packs root", file.name)
            return
        }
        runCatching {
            SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                runCatching { db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() } }
                runCatching { db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() } }
            }
        }.onFailure { Log.w("OslerPack", "Could not normalize ${file.name}: ${it.message}", it) }
        runCatching {
            val wal = File(path + "-wal")
            val shm = File(path + "-shm")
            if (wal.canonicalPath.startsWith(rootPath + File.separator)) wal.delete()
            if (shm.canonicalPath.startsWith(rootPath + File.separator)) shm.delete()
        }
    }

    /** Deletes an installed pack folder (only inside our own packs root). */
    fun delete(folderName: String) {
        val safe = sanitize(folderName).ifBlank { return }
        val dir = File(root, safe)
        val rootPath = root.canonicalPath
        val dirPath = runCatching { dir.canonicalPath }.getOrNull() ?: return
        if (dir.isDirectory && dirPath.startsWith(rootPath + File.separator)) {
            runCatching { dir.deleteRecursively() }
            runCatching { OslerDb(appContext).removeModuleSearch(safe) }
            AppLog.i("PackStore", "Deleted pack folder", safe)
        }
    }


    private fun isSymlink(file: File): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            java.nio.file.Files.isSymbolicLink(file.toPath())
        } else {
            val canon = file.canonicalFile
            val abs = file.absoluteFile
            canon.path != abs.path
        }
    }.getOrDefault(false)
    private fun sanitize(raw: String): String =
        raw.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("""\.{2,}"""), "_")
            .trim('.', '_')
            .take(64)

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
