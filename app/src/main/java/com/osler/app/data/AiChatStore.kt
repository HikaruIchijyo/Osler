package com.osler.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // user | assistant
    val text: String,
    val at: Long = System.currentTimeMillis(),
    val sourcesJson: String = "",
)

data class AiChatThread(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New chat",
    val folder: String = "",
    val moduleTitle: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<AiChatMessage> = emptyList(),
    /** Stable identity for contextual "Ask AI" (one thread per item). Blank for freeform chats. */
    val contextKey: String = "",
    val contextType: String = "",
    val contextJson: String = "",
)

/**
 * Local-only AI chat history in a versioned SQLite database (app-private files dir, not covered
 * by Android Auto Backup; app also declares allowBackup=false). Legacy JSON chat files are
 * imported once into the DB and kept under `.migrated` names so no user data is deleted.
 * Nothing leaves the device except the prompt content sent to Gemini when the user explicitly
 * taps Ask. Chats are exported/imported in [StudyBackup] (API keys and consent are not).
 */
class AiChatStore(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "ai_chats").apply { mkdirs() }
    private val dbFile = File(dir, "chats.db")
    private val lock = Any()

    init {
        synchronized(lock) {
            // Migrate once, only when the DB is being created for an existing JSON-era install.
            val firstRun = !dbFile.isFile
            val hasLegacyIndex = firstRun && File(dir, "index.json").isFile
            val db = openRaw()
            try {
                if (hasLegacyIndex) migrateLegacy(db)
            } finally {
                db.close()
            }
        }
    }

    fun list(): List<AiChatThread> = withDb { db ->
        db.rawQuery(
            "SELECT id,title,folder,module_title,created_at,updated_at,context_key,context_type,context_json FROM threads ORDER BY updated_at DESC LIMIT $MAX_THREADS",
            null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        AiChatThread(
                            id = c.getString(0),
                            title = c.getString(1).orEmpty(),
                            folder = c.getString(2).orEmpty(),
                            moduleTitle = c.getString(3).orEmpty(),
                            createdAt = c.getLong(4),
                            updatedAt = c.getLong(5),
                            contextKey = runCatching { c.getString(6) }.getOrNull().orEmpty(),
                            contextType = runCatching { c.getString(7) }.getOrNull().orEmpty(),
                            contextJson = runCatching { c.getString(8) }.getOrNull().orEmpty(),
                        )
                    )
                }
            }
        }
    }

    fun load(id: String): AiChatThread? = withDb { db ->
        val key = safeId(id)
        val thread = db.rawQuery(
            "SELECT id,title,folder,module_title,created_at,updated_at,context_key,context_type,context_json FROM threads WHERE id=? LIMIT 1",
            arrayOf(key),
        ).use { c ->
            if (!c.moveToFirst()) null else AiChatThread(
                id = c.getString(0),
                title = c.getString(1).orEmpty(),
                folder = c.getString(2).orEmpty(),
                moduleTitle = c.getString(3).orEmpty(),
                createdAt = c.getLong(4),
                updatedAt = c.getLong(5),
                contextKey = runCatching { c.getString(6) }.getOrNull().orEmpty(),
                contextType = runCatching { c.getString(7) }.getOrNull().orEmpty(),
                contextJson = runCatching { c.getString(8) }.getOrNull().orEmpty(),
            )
        }
        if (thread == null) null else {
            val messages = db.rawQuery(
                "SELECT id,role,text,at,sources_json FROM messages WHERE thread_id=? ORDER BY seq ASC",
                arrayOf(thread.id),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            AiChatMessage(
                                id = c.getString(0),
                                role = c.getString(1),
                                text = c.getString(2).orEmpty(),
                                at = c.getLong(3),
                                sourcesJson = runCatching { c.getString(4) }.getOrNull().orEmpty(),
                            )
                        )
                    }
                }
            }
            thread.copy(messages = messages)
        }
    }

    fun findByContextKey(contextKey: String): AiChatThread? = withDb { db ->
        val key = contextKey.trim().take(MAX_META)
        if (key.isBlank()) return@withDb null
        val id = db.rawQuery(
            "SELECT id FROM threads WHERE context_key=? ORDER BY updated_at DESC LIMIT 1",
            arrayOf(key),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: return@withDb null
        load(id)
    }

    fun create(
        folder: String = "",
        moduleTitle: String = "",
        firstUserText: String = "",
        contextKey: String = "",
        contextType: String = "",
        contextJson: String = "",
    ): AiChatThread {
        val title = makeTitle(firstUserText, moduleTitle)
        val now = System.currentTimeMillis()
        val thread = AiChatThread(
            title = title,
            folder = folder,
            moduleTitle = moduleTitle,
            createdAt = now,
            updatedAt = now,
            contextKey = contextKey.trim().take(MAX_META),
            contextType = contextType.trim().take(MAX_META),
            contextJson = contextJson.trim().take(MAX_CONTEXT_JSON),
        )
        save(thread)
        return thread
    }

    fun openOrCreateContext(
        contextKey: String,
        folder: String = "",
        moduleTitle: String = "",
        title: String = "",
        contextType: String = "",
        contextJson: String = "",
    ): AiChatThread {
        val key = contextKey.trim().take(MAX_META)
        val existing = findByContextKey(key)
        if (existing != null) {
            val next = existing.copy(
                folder = folder.ifBlank { existing.folder },
                moduleTitle = moduleTitle.ifBlank { existing.moduleTitle },
                title = if (existing.title.isBlank() || existing.title == "New chat") title.ifBlank { existing.title } else existing.title,
                contextType = contextType.ifBlank { existing.contextType },
                contextJson = contextJson.ifBlank { existing.contextJson },
            )
            if (next != existing) save(next.copy(updatedAt = System.currentTimeMillis()))
            return load(existing.id) ?: next
        }
        return create(
            folder = folder,
            moduleTitle = moduleTitle,
            firstUserText = title,
            contextKey = key,
            contextType = contextType,
            contextJson = contextJson,
        ).let { if (title.isNotBlank()) { val t = it.copy(title = title.take(MAX_TITLE)); save(t); t } else it }
    }

    fun save(thread: AiChatThread) = withDb { db ->
        db.beginTransaction()
        try {
            saveInTx(db, thread)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun appendMessage(id: String, message: AiChatMessage): AiChatThread? {
        val existing = load(id) ?: return null
        val title = if (existing.messages.none { it.role == "user" } && message.role == "user") {
            makeTitle(message.text, existing.moduleTitle)
        } else existing.title
        val updated = existing.copy(
            title = title,
            updatedAt = System.currentTimeMillis(),
            messages = existing.messages + message,
        )
        save(updated)
        return updated
    }

    fun delete(id: String) = withDb { db ->
        val key = safeId(id)
        db.beginTransaction()
        try {
            db.delete("messages", "thread_id=?", arrayOf(key))
            db.delete("threads", "id=?", arrayOf(key))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun rename(id: String, title: String) {
        val t = load(id) ?: return
        save(t.copy(title = title.take(MAX_TITLE).ifBlank { "New chat" }, updatedAt = System.currentTimeMillis()))
    }

    fun touchMeta(id: String, folder: String = "", moduleTitle: String = "") {
        val t = load(id) ?: return
        val nextFolder = folder.ifBlank { t.folder }
        val nextTitle = moduleTitle.ifBlank { t.moduleTitle }
        if (nextFolder == t.folder && nextTitle == t.moduleTitle) return
        save(t.copy(folder = nextFolder, moduleTitle = nextTitle, updatedAt = System.currentTimeMillis()))
    }

    /** Full bounded snapshot for [StudyBackup.build]. */
    fun exportAll(): List<AiChatThread> = withDb { db ->
        val threads = db.rawQuery(
            "SELECT id,title,folder,module_title,created_at,updated_at FROM threads ORDER BY updated_at DESC LIMIT $MAX_THREADS",
            null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        AiChatThread(
                            id = c.getString(0),
                            title = c.getString(1).orEmpty(),
                            folder = c.getString(2).orEmpty(),
                            moduleTitle = c.getString(3).orEmpty(),
                            createdAt = c.getLong(4),
                            updatedAt = c.getLong(5),
                        )
                    )
                }
            }
        }
        threads.map { t ->
            val messages = db.rawQuery(
                "SELECT id,role,text,at,sources_json FROM messages WHERE thread_id=? ORDER BY seq ASC LIMIT $MAX_MESSAGES",
                arrayOf(t.id),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(AiChatMessage(c.getString(0), c.getString(1), c.getString(2).orEmpty(), c.getLong(3), runCatching { c.getString(4) }.getOrNull().orEmpty()))
                    }
                }
            }
            t.copy(messages = messages)
        }
    }

    /** Applies a validated backup snapshot in one transaction; rolls back on any failure. */
    fun restoreAll(threads: List<AiChatThread>, replace: Boolean): Int = withDb { db ->
        db.beginTransaction()
        try {
            if (replace) {
                db.delete("messages", null, null)
                db.delete("threads", null, null)
            }
            val bounded = threads.take(MAX_THREADS)
            bounded.forEach { saveInTx(db, it) }
            db.setTransactionSuccessful()
            bounded.size
        } finally {
            db.endTransaction()
        }
    }

    private fun saveInTx(db: SQLiteDatabase, thread: AiChatThread) {
        val trimmed = thread.copy(
            id = safeId(thread.id),
            title = thread.title.take(MAX_TITLE).ifBlank { "New chat" },
            folder = thread.folder.take(MAX_META),
            moduleTitle = thread.moduleTitle.take(MAX_META),
            contextKey = thread.contextKey.trim().take(MAX_META),
            contextType = thread.contextType.trim().take(MAX_META),
            contextJson = thread.contextJson.trim().take(MAX_CONTEXT_JSON),
            messages = thread.messages.takeLast(MAX_MESSAGES).map {
                it.copy(
                    id = safeId(it.id),
                    role = if (it.role == "assistant") "assistant" else "user",
                    text = it.text.take(MAX_TEXT),
                )
            }.filter { it.text.isNotBlank() },
        )
        db.insertWithOnConflict(
            "threads",
            null,
            ContentValues().apply {
                put("id", trimmed.id)
                put("title", trimmed.title)
                put("folder", trimmed.folder)
                put("module_title", trimmed.moduleTitle)
                put("created_at", trimmed.createdAt)
                put("updated_at", trimmed.updatedAt)
                put("context_key", trimmed.contextKey)
                put("context_type", trimmed.contextType)
                put("context_json", trimmed.contextJson)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        db.delete("messages", "thread_id=?", arrayOf(trimmed.id))
        trimmed.messages.forEachIndexed { seq, m ->
            db.insertWithOnConflict(
                "messages",
                null,
                ContentValues().apply {
                    put("id", m.id)
                    put("thread_id", trimmed.id)
                    put("role", m.role)
                    put("text", m.text)
                    put("at", m.at)
                    put("seq", seq)
                    put("sources_json", m.sourcesJson.take(MAX_SOURCES_JSON))
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
        db.execSQL("DELETE FROM threads WHERE id NOT IN (SELECT id FROM threads ORDER BY updated_at DESC LIMIT $MAX_THREADS)")
        db.execSQL("DELETE FROM messages WHERE thread_id NOT IN (SELECT id FROM threads)")
    }

    private fun openRaw(): SQLiteDatabase {
        val db = SQLiteDatabase.openOrCreateDatabase(dbFile.path, null)
        try {
            val version = userVersion(db)
            require(version <= DB_VERSION) { "Unsupported local AI chat database version: $version" }
            if (version == 0) {
                db.beginTransaction()
                try {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS threads (" +
                            "id TEXT PRIMARY KEY, title TEXT NOT NULL, folder TEXT NOT NULL, " +
                            "module_title TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, " +
                            "context_key TEXT NOT NULL DEFAULT '', context_type TEXT NOT NULL DEFAULT '', context_json TEXT NOT NULL DEFAULT '')",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS messages (" +
                            "id TEXT PRIMARY KEY, thread_id TEXT NOT NULL, role TEXT NOT NULL, " +
                            "text TEXT NOT NULL, at INTEGER NOT NULL, seq INTEGER NOT NULL, " +
                            "sources_json TEXT NOT NULL DEFAULT '')",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_thread ON messages(thread_id, seq)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS idx_threads_context ON threads(context_key, updated_at DESC)")
                    db.execSQL("PRAGMA user_version = $DB_VERSION")
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            } else if (version < DB_VERSION) {
                db.beginTransaction()
                try {
                    if (version < 2) {
                        runCatching { db.execSQL("ALTER TABLE messages ADD COLUMN sources_json TEXT NOT NULL DEFAULT ''") }
                    }
                    if (version < 3) {
                        runCatching { db.execSQL("ALTER TABLE threads ADD COLUMN context_key TEXT NOT NULL DEFAULT ''") }
                        runCatching { db.execSQL("ALTER TABLE threads ADD COLUMN context_type TEXT NOT NULL DEFAULT ''") }
                        runCatching { db.execSQL("ALTER TABLE threads ADD COLUMN context_json TEXT NOT NULL DEFAULT ''") }
                        runCatching { db.execSQL("CREATE INDEX IF NOT EXISTS idx_threads_context ON threads(context_key, updated_at DESC)") }
                    }
                    db.execSQL("PRAGMA user_version = $DB_VERSION")
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            return db
        } catch (t: Throwable) {
            db.close()
            throw t
        }
    }

    private fun userVersion(db: SQLiteDatabase): Int =
        db.rawQuery("PRAGMA user_version", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private inline fun <T> withDb(block: (SQLiteDatabase) -> T): T = synchronized(lock) {
        val db = openRaw()
        try {
            block(db)
        } finally {
            runCatching { db.close() }
        }
    }

    /** One-time import of the pre-SQLite JSON chat files, keeping originals as `.migrated`. */
    private fun migrateLegacy(db: SQLiteDatabase) {
        val index = File(dir, "index.json")
        if (!index.isFile) return
        val legacy = runCatching {
            val arr = JSONArray(index.readText())
            buildList {
                for (i in 0 until minOf(arr.length(), MAX_THREADS)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    val meta = AiChatThread(
                        id = id,
                        title = o.optString("title").ifBlank { "New chat" },
                        folder = o.optString("folder"),
                        moduleTitle = o.optString("moduleTitle"),
                        createdAt = o.optLong("createdAt", 0L),
                        updatedAt = o.optLong("updatedAt", 0L),
                    )
                    val file = legacyFile(id)
                    val full = if (file.isFile) runCatching { parseThread(JSONObject(file.readText())) }.getOrNull() else null
                    add(if (full == null) meta else meta.copy(messages = full.messages))
                }
            }
        }.getOrDefault(emptyList())
        db.beginTransaction()
        try {
            legacy.forEach { saveInTx(db, it) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        runCatching { index.renameTo(File(dir, "index.json.migrated")) }
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".json")) {
                runCatching { f.renameTo(File(dir, f.name + ".migrated")) }
            }
        }
    }

    private fun legacyFile(id: String): File = File(dir, "${safeId(id)}.json")

    private fun safeId(id: String): String =
        id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64).ifBlank { "chat" }

    private fun makeTitle(firstUserText: String, moduleTitle: String): String {
        val base = firstUserText.lineSequence().firstOrNull()?.trim().orEmpty()
        val t = when {
            base.isNotBlank() -> base
            moduleTitle.isNotBlank() -> "Chat about $moduleTitle"
            else -> "New chat"
        }
        return t.take(60).ifBlank { "New chat" }
    }

    private fun parseThread(o: JSONObject): AiChatThread {
        val msgs = ArrayList<AiChatMessage>()
        val arr = o.optJSONArray("messages") ?: JSONArray()
        for (i in 0 until minOf(arr.length(), MAX_MESSAGES)) {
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

    companion object {
        const val DB_VERSION = 3
        const val MAX_THREADS = 100
        const val MAX_MESSAGES = 120
        const val MAX_TEXT = 8000
        private const val MAX_TITLE = 80
        private const val MAX_META = 120
        private const val MAX_CONTEXT_JSON = 4000
        private const val MAX_SOURCES_JSON = 4000
    }
}
