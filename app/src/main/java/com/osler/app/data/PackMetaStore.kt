package com.osler.app.data

import android.content.Context
import org.json.JSONObject

/** Per-installed-pack local overrides (grouping/name/source label). Does not touch the pack DB. */
data class PackMeta(
    val group: String = "",
    val displayName: String = "",
    val sourceLabel: String = "",
)

class PackMetaStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("osler_pack_meta", Context.MODE_PRIVATE)

    fun get(folderName: String): PackMeta {
        val raw = prefs.getString(key(folderName), null) ?: return PackMeta()
        return runCatching {
            val o = JSONObject(raw)
            PackMeta(
                group = o.optString("group", ""),
                displayName = o.optString("displayName", ""),
                sourceLabel = o.optString("sourceLabel", ""),
            )
        }.getOrDefault(PackMeta())
    }

    fun set(folderName: String, meta: PackMeta) {
        val clean = PackMeta(meta.group.trim(), meta.displayName.trim(), meta.sourceLabel.trim())
        val o = JSONObject().apply {
            put("group", clean.group)
            put("displayName", clean.displayName)
            put("sourceLabel", clean.sourceLabel)
        }
        // commit(): local overrides are durable settings, not disposable cache.
        prefs.edit().putString(key(folderName), o.toString()).commit()
    }

    fun clear(folderName: String) {
        prefs.edit().remove(key(folderName)).commit()
    }

    fun all(): Map<String, PackMeta> {
        val out = LinkedHashMap<String, PackMeta>()
        for ((k, v) in prefs.all) {
            if (!k.startsWith("meta_") || v !is String) continue
            val folder = k.removePrefix("meta_")
            runCatching {
                val o = JSONObject(v)
                out[folder] = PackMeta(
                    group = o.optString("group", ""),
                    displayName = o.optString("displayName", ""),
                    sourceLabel = o.optString("sourceLabel", ""),
                )
            }
        }
        return out
    }

    private fun key(folderName: String) = "meta_$folderName"
}

/** Display title with local override. */
fun PackInfo.displayTitle(meta: PackMeta? = null): String =
    meta?.displayName?.takeIf { it.isNotBlank() } ?: title

/** Source label with local override, then manifest, then id. */
fun PackInfo.displaySource(meta: PackMeta? = null): String =
    meta?.sourceLabel?.takeIf { it.isNotBlank() } ?: sourceLabel().ifBlank { id.ifBlank { folderName } }
