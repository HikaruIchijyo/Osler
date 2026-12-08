package com.osler.app.data

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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

    /** The SQLite file that holds a pack's questions, if it shipped one. */
    fun databaseFile(pack: PackInfo): File? {
        val dir = File(root, pack.folderName)
        if (!dir.isDirectory) return null
        pack.dbName.takeIf { it.isNotBlank() }?.let { name ->
            File(dir, name).takeIf { it.isFile }?.let { return it }
        }
        return dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".db", ignoreCase = true) }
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

    /**
     * Installs a pack from a zip stream. Handles zips whose entry names use Windows separators
     * (`folder\manifest.json`) and archives that wrap everything in one top-level folder.
     * Returns the installed pack, or throws with a message for the import screen. When the pack id is
     * already installed it throws [AlreadyInstalledException] unless [replace] is true.
     */
    fun importZip(input: InputStream, replace: Boolean = false): PackInfo {
        root.mkdirs()
        val temp = File(root, ".incoming-${System.currentTimeMillis()}")
        if (!temp.mkdirs()) error("Could not create a temporary folder")
        try {
            var count = 0
            ZipInputStream(BufferedInputStream(input, 1 shl 16)).use { zin ->
                var entry = zin.nextEntry
                while (entry != null) {
                    val parts = entry.name.replace('\\', '/').split('/')
                        .filter { it.isNotEmpty() && it != "." && it != ".." }
                    if (!entry.isDirectory && parts.isNotEmpty()) {
                        val target = File(temp, parts.joinToString("/"))
                        if (!target.canonicalPath.startsWith(temp.canonicalPath + File.separator)) {
                            error("The pack contains an unsafe file path")
                        }
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out -> zin.copyTo(out) }
                        count++
                    }
                    zin.closeEntry()
                    entry = zin.nextEntry
                }
            }
            if (count == 0) error("That file is empty")

            val source = findManifestDir(temp) ?: error("No manifest.json found — is this an Osler pack?")
            val draft = parse(source) ?: error("The pack's manifest.json couldn't be read")
            val folder = sanitize(draft.id)
            if (folder.isBlank()) error("The pack has no id")

            val target = File(root, folder)
            if (target.exists()) {
                // Same pack id already installed: say so instead of silently overwriting it.
                if (!replace) parse(target)?.let { throw AlreadyInstalledException(it) }
                target.deleteRecursively()
            }
            copyTree(source, target)

            val installed = parse(target) ?: error("The pack couldn't be installed")
            val kind = installed.type.lowercase()
            val needsDb = kind in setOf("qbank", "q-bank", "quiz", "mcq", "flashcard", "flashcards", "cards") || kind.isBlank()
            if (needsDb && databaseFile(installed) == null) {
                target.deleteRecursively()
                error("The pack is missing its database file")
            }
            PackCache.clear()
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

    private fun sanitize(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_').take(64)

    /** True when a zip looks like an Osler pack, used for a quick pre-check before reading. */
    fun looksLikePack(fileName: String): Boolean =
        fileName.endsWith(".zip", true) || fileName.endsWith(".osler", true)
}
