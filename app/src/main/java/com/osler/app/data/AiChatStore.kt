package com.osler.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // user | assistant
    val text: String,
    val at: Long = System.currentTimeMillis(),
)

data class AiChatThread(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New chat",
    val folder: String = "",
    val moduleTitle: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<AiChatMessage> = emptyList(),
)

/**
 * Local-only AI chat history. Stored in app files dir (not backed up by Auto Backup manifest
 * rules; app also declares allowBackup=false). Never leaves device except the normal prompt
 * content sent to Gemini when the user explicitly asks.
 */
class AiChatStore(context: Context) {
    private val dir = File(context.filesDir, "ai_chats").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val lock = Any()

    fun list(): List<AiChatThread> = synchronized(lock) {
        readIndex().sortedByDescending { it.updatedAt }
    }

    fun load(id: String): AiChatThread? = synchronized(lock) {
        val file = threadFile(id)
        if (!file.isFile) return null
        runCatching { parseThread(JSONObject(file.readText())) }.getOrNull()
    }

    fun create(folder: String = "", moduleTitle: String = "", firstUserText: String = ""): AiChatThread {
        val title = makeTitle(firstUserText, moduleTitle)
        val now = System.currentTimeMillis()
        val thread = AiChatThread(
            title = title,
            folder = folder,
            moduleTitle = moduleTitle,
            createdAt = now,
            updatedAt = now,
        )
        save(thread)
        return thread
    }

    fun save(thread: AiChatThread) = synchronized(lock) {
        val trimmed = thread.copy(
            title = thread.title.take(80).ifBlank { "New chat" },
            messages = thread.messages.takeLast(120).map {
                it.copy(text = it.text.take(8000), role = if (it.role == "assistant") "assistant" else "user")
            },
        )
        threadFile(trimmed.id).writeText(encodeThread(trimmed).toString())
        val idx = readIndex().filter { it.id != trimmed.id } + trimmed.copy(messages = emptyList())
        writeIndex(idx)
    }

    fun appendMessage(id: String, message: AiChatMessage): AiChatThread? = synchronized(lock) {
        val t = load(id) ?: return null
        val title = if (t.messages.none { it.role == "user" } && message.role == "user") makeTitle(message.text, t.moduleTitle) else t.title
        val updated = t.copy(
            title = title,
            updatedAt = System.currentTimeMillis(),
            messages = t.messages + message,
        )
        save(updated)
        updated
    }

    fun delete(id: String) = synchronized(lock) {
        threadFile(id).delete()
        writeIndex(readIndex().filter { it.id != id })
    }

    fun rename(id: String, title: String) = synchronized(lock) {
        val t = load(id) ?: return
        save(t.copy(title = title.take(80).ifBlank { "New chat" }, updatedAt = System.currentTimeMillis()))
    }

    fun touchMeta(id: String, folder: String = "", moduleTitle: String = "") = synchronized(lock) {
        val t = load(id) ?: return
        val nextFolder = folder.ifBlank { t.folder }
        val nextTitle = moduleTitle.ifBlank { t.moduleTitle }
        if (nextFolder == t.folder && nextTitle == t.moduleTitle) return
        save(t.copy(folder = nextFolder, moduleTitle = nextTitle, updatedAt = System.currentTimeMillis()))
    }

    private fun threadFile(id: String): File = File(dir, "${safeId(id)}.json")

    private fun safeId(id: String): String = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64).ifBlank { "chat" }

    private fun makeTitle(firstUserText: String, moduleTitle: String): String {
        val base = firstUserText.lineSequence().firstOrNull()?.trim().orEmpty()
        val t = when {
            base.isNotBlank() -> base
            moduleTitle.isNotBlank() -> "Chat about $moduleTitle"
            else -> "New chat"
        }
        return t.take(60).ifBlank { "New chat" }
    }

    private fun readIndex(): List<AiChatThread> {
        if (!indexFile.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    add(
                        AiChatThread(
                            id = id,
                            title = o.optString("title").ifBlank { "New chat" },
                            folder = o.optString("folder"),
                            moduleTitle = o.optString("moduleTitle"),
                            createdAt = o.optLong("createdAt", 0L),
                            updatedAt = o.optLong("updatedAt", 0L),
                            messages = emptyList(),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndex(threads: List<AiChatThread>) {
        val arr = JSONArray()
        threads.sortedByDescending { it.updatedAt }.take(100).forEach { t ->
            arr.put(JSONObject()
                .put("id", t.id)
                .put("title", t.title)
                .put("folder", t.folder)
                .put("moduleTitle", t.moduleTitle)
                .put("createdAt", t.createdAt)
                .put("updatedAt", t.updatedAt))
        }
        indexFile.writeText(arr.toString())
    }

    private fun encodeThread(t: AiChatThread): JSONObject {
        val msgs = JSONArray()
        t.messages.forEach { m ->
            msgs.put(JSONObject().put("id", m.id).put("role", m.role).put("text", m.text).put("at", m.at))
        }
        return JSONObject()
            .put("id", t.id)
            .put("title", t.title)
            .put("folder", t.folder)
            .put("moduleTitle", t.moduleTitle)
            .put("createdAt", t.createdAt)
            .put("updatedAt", t.updatedAt)
            .put("messages", msgs)
    }

    private fun parseThread(o: JSONObject): AiChatThread {
        val msgs = ArrayList<AiChatMessage>()
        val arr = o.optJSONArray("messages") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val role = if (m.optString("role") == "assistant") "assistant" else "user"
            val text = m.optString("text")
            if (text.isBlank()) continue
            msgs += AiChatMessage(
                id = m.optString("id").ifBlank { UUID.randomUUID().toString() },
                role = role,
                text = text,
                at = m.optLong("at", 0L),
            )
        }
        return AiChatThread(
            id = o.optString("id"),
            title = o.optString("title").ifBlank { "New chat" },
            folder = o.optString("folder"),
            moduleTitle = o.optString("moduleTitle"),
            createdAt = o.optLong("createdAt", 0L),
            updatedAt = o.optLong("updatedAt", 0L),
            messages = msgs,
        )
    }
}
