package com.osler.app.data

import android.content.Context
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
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
)

/**
 * Real pack store. Packs live in their own folder under the app's files dir
 * (`/data/user/0/com.osler.app/files/packs/<folder>/manifest.json`); the app itself ships no
 * medical data. Discovery is a plain folder scan + manifest read, so an imported pack shows up here
 * without any app restart beyond the next scan.
 */
class PackStore(context: Context) {
    val root: File = File(context.filesDir, "packs")

    fun installedPacks(): List<PackInfo> {
        val found = mutableListOf<PackInfo>()
        if (!root.isDirectory) return found
        root.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            val manifest = File(dir, "manifest.json")
            if (!manifest.isFile) return@forEach
            runCatching {
                val obj = Json { ignoreUnknownKeys = true; isLenient = true }.parseToJsonElement(manifest.readText()).jsonObject
                found += PackInfo(
                    id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: dir.name,
                    title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: dir.name,
                    type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    version = obj["version"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    folderName = dir.name,
                    installedAt = obj["installed_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
        }
        return found.sortedBy { it.folderName }
    }
}
