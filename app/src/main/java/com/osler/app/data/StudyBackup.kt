package com.osler.app.data

import android.content.Context
import com.osler.app.ui.theme.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

/**
 * Builds a portable JSON snapshot of everything the learner has done on this device: settings,
 * answers and review schedules, bookmarks, notes, highlights and the last article read per pack.
 * The packs themselves are not copied — only the study data keyed by their install folder.
 *
 * Restore treats the file as untrusted input: only folders of installed packs are accepted, item
 * keys and collection sizes are bounded, and note strings are re-sanitized at the write boundary.
 */
object StudyBackup {

    /** A backup with inline note pictures can be large; this cap stops a crafted file eating RAM. */
    const val BACKUP_MAX_BYTES = 128 * 1024 * 1024

    /** Backup schema version. v1 files (no version/checksum) are still accepted on restore. */
    const val FORMAT_VERSION = 2
    private const val MAX_PACKS = 200
    private const val MAX_ITEMS = 20_000
    private const val MAX_KEY = 200
    private const val MAX_MARK = 4096
    private const val MAX_DOCK_ROUTES = 16
    private const val MAX_AI_CHATS = AiChatStore.MAX_THREADS
    private const val MAX_AI_MESSAGES = AiChatStore.MAX_MESSAGES
    private const val MAX_AI_TEXT = AiChatStore.MAX_TEXT
    private const val MAX_AI_PROMPTS = AiPrompts.MAX_PROMPTS * 2000
    private val ITEM_KEY = Regex("^[A-Za-z0-9._:#-]{1,$MAX_KEY}$")
    private val FOLDER_KEY = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")

    /** Counts of what a restore applied, so the UI can report chats as well as packs. */
    data class RestoreResult(val packs: Int = 0, val chats: Int = 0)

    /** One fully parsed, bounded pack, ready to apply. Populated before any device write. */
    private data class RestoredPack(
        val folder: String,
        val answered: Set<Int>,
        val correct: Set<Int>,
        val srs: Map<Int, String>,
        val choices: Map<Int, Int>,
        val bookmarks: List<String>,
        val notes: Map<String, String>,
        val highlights: Map<String, Set<String>>,
        val lastDoc: Int?,
        val lastDocTitle: String,
    )

    fun build(context: Context, settings: AppSettings): JSONObject {
        val progress = ProgressStore(context)
        val study = StudyStore(context)
        val root = JSONObject()
        root.put("app", "Osler")
        root.put("version", com.osler.app.BuildConfig.VERSION_NAME)
        root.put("backupFormat", FORMAT_VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        root.put("settings", JSONObject().apply {
            put("mode", settings.mode.name)
            put("accent", settings.accent)
            put("dynamicColor", settings.dynamicColor)
            put("haptics", settings.haptics)
            put("reduceMotion", settings.reduceMotion)
            put("qbankStyle", settings.qbankStyle)
            put("iconStyle", settings.iconStyle)
            put("readerTextSize", settings.readerTextSize)
            put("contentFont", settings.contentFont)
            put("uiStyle", settings.uiStyle)
            put("glass", settings.glass)
            put("dockRoutes", JSONArray(settings.dockRoutes.take(MAX_DOCK_ROUTES)))
            put("dockPosition", settings.dockPosition)
            put("examName", settings.examName.take(120))
            put("examDateEpochDay", settings.examDateEpochDay)
            put("examQuestionsTarget", settings.examQuestionsTarget.coerceIn(0, 200000))
            put("qotdDateEpochDay", settings.qotdDateEpochDay)
            put("qotdPack", settings.qotdPack.take(256))
            put("qotdQuestionId", settings.qotdQuestionId.coerceAtLeast(0))
            put("qotdStreak", settings.qotdStreak.coerceAtLeast(0))
            put("qotdLastAnsweredEpochDay", settings.qotdLastAnsweredEpochDay)
            put("qotdEnabled", settings.qotdEnabled)
            put("qotdLastCorrect", settings.qotdLastCorrect)
            put("qotdHistoryJson", settings.qotdHistoryJson.take(20000))
            put("doctordleEnabled", settings.doctordleEnabled)
            put("doctordleDateEpochDay", settings.doctordleDateEpochDay)
            put("doctordleCaseId", settings.doctordleCaseId.take(200))
            put("doctordleGuessesJson", settings.doctordleGuessesJson.take(20000))
            put("doctordleSolved", settings.doctordleSolved)
            put("doctordleStreak", settings.doctordleStreak.coerceAtLeast(0))
            put("doctordleLastAnsweredEpochDay", settings.doctordleLastAnsweredEpochDay)
            put("doctordleHistoryJson", settings.doctordleHistoryJson.take(80000))
            put("examBankFolders", settings.examBankFolders.take(2000))
            put("examTemplate", settings.examTemplate.take(64))
            put("examPlansJson", settings.examPlansJson.take(20000))
            put("activeExamPlanId", settings.activeExamPlanId.take(120))
            // Non-secret AI preferences (prompts, model choice, active prompt) travel with the
            // backup; aiConsent and API keys stay device-local so restoring a file from someone
            // else never switches on their cloud assistant or imports a credential.
            put("aiModel", settings.aiModel.take(120))
            put("aiPromptsJson", settings.aiPromptsJson.take(MAX_AI_PROMPTS))
            put("aiActivePromptId", settings.aiActivePromptId.take(64))
            put("aiShowSources", settings.aiShowSources)
            put("aiSuggestions", settings.aiSuggestions)
            put("aiAllowImages", settings.aiAllowImages)
            put("aiConcise", settings.aiConcise)
            put("aiOnlineSources", settings.aiOnlineSources)
            // debugLogging is intentionally device-local: a shared backup must not re-enable
            // verbose logcat output on another phone.
        })

        val folders = linkedSetOf<String>()
        folders += progress.trackedPacks()
        folders += PackStore(context).installedPacks().map { it.folderName }

        val packs = JSONArray()
        folders.sorted().forEach { folder ->
            val answered = progress.answered(folder)
            val correct = progress.correct(folder)
            val bookmarks = study.bookmarks(folder)
            val notes = study.notes(folder)
            val highlights = study.allHighlights(folder)
            val srs = progress.srsEntries(folder)
            val choices = progress.choiceEntries(folder)
            val lastDoc = study.lastDoc(folder)

            if (answered.isEmpty() && bookmarks.isEmpty() && notes.isEmpty() &&
                highlights.isEmpty() && srs.isEmpty() && choices.isEmpty() && lastDoc == null
            ) return@forEach

            packs.put(JSONObject().apply {
                put("folder", folder)
                put("answered", JSONArray(answered.sorted()))
                put("correct", JSONArray(correct.sorted()))
                put("srs", JSONObject().apply { srs.forEach { (id, raw) -> put(id.toString(), raw) } })
                put("choices", JSONObject().apply { choices.forEach { (id, choice) -> put(id.toString(), choice) } })
                put("bookmarks", JSONArray(bookmarks))
                put("notes", JSONObject().apply { notes.forEach { (item, text) -> put(item, text) } })
                put("highlights", JSONObject().apply {
                    highlights.groupBy({ it.first }, { it.second }).forEach { (item, marks) ->
                        put(item, JSONArray(marks.map { it.encode() }))
                    }
                })
                if (lastDoc != null) {
                    put("lastDoc", lastDoc)
                    put("lastDocTitle", study.lastDocTitle(folder))
                }
            })
        }
        root.put("packs", packs)
        val chats = JSONArray()
        AiChatStore(context).exportAll().forEach { t ->
            val msgs = JSONArray()
            t.messages.take(MAX_AI_MESSAGES).forEach { m ->
                msgs.put(
                    JSONObject()
                        .put("id", m.id.take(64))
                        .put("role", if (m.role == "assistant") "assistant" else "user")
                        .put("text", m.text.take(MAX_AI_TEXT))
                        .put("at", m.at),
                )
            }
            chats.put(
                JSONObject()
                    .put("id", t.id.take(64))
                    .put("title", t.title.take(80))
                    .put("folder", t.folder.take(120))
                    .put("moduleTitle", t.moduleTitle.take(120))
                    .put("createdAt", t.createdAt)
                    .put("updatedAt", t.updatedAt)
                    .put("messages", msgs),
            )
        }
        root.put("aiChats", chats)
        root.put("oslerDb", OslerDb(context).exportAll())
        // Checksum covers every other field, so a truncated or hand-edited file is rejected on
        // restore before any device data is touched. org.json uses insertion-ordered maps, so a
        // parse + re-serialise round trip reproduces exactly the string hashed here.
        root.put("checksum", sha256(root.toString()))
        return root
    }

    /** Settings from a backup, falling back to the current ones for anything missing. */
    fun restoreSettings(root: JSONObject, current: AppSettings): AppSettings {
        val s = root.optJSONObject("settings") ?: return current
        val allowedTemplates = setOf("usmle", "fcps", "plab", "mrcp", "amc", "mbbs", "nle", "custom")
        val examTemplate = s.optString("examTemplate", current.examTemplate).take(64).trim().lowercase()
            .takeIf { it in allowedTemplates } ?: current.examTemplate
        val examBankFolders = s.optString("examBankFolders", current.examBankFolders).take(2000)
            .split(',').map { it.trim() }.filter { folder ->
                folder.isNotBlank() && folder.length <= 120 && !folder.contains('/') && !folder.contains('\\')
            }
            .distinct().take(100).joinToString(",")
        val contentFont = s.optString("contentFont", current.contentFont).take(64)
        return current.copy(
            mode = runCatching { com.osler.app.ui.theme.ThemeMode.valueOf(s.optString("mode")) }.getOrDefault(current.mode),
            accent = s.optInt("accent", current.accent),
            dynamicColor = s.optBoolean("dynamicColor", current.dynamicColor),
            haptics = s.optBoolean("haptics", current.haptics),
            reduceMotion = s.optBoolean("reduceMotion", current.reduceMotion),
            qbankStyle = s.optInt("qbankStyle", current.qbankStyle),
            iconStyle = s.optInt("iconStyle", current.iconStyle),
            readerTextSize = s.optInt("readerTextSize", current.readerTextSize),
            contentFont = if (contentFont.contains('/') || contentFont.contains('\\')) current.contentFont else contentFont,
            uiStyle = s.optInt("uiStyle", current.uiStyle),
            glass = s.optBoolean("glass", current.glass),
            dockRoutes = s.optJSONArray("dockRoutes")?.let { arr ->
                (0 until minOf(arr.length(), MAX_DOCK_ROUTES)).map { arr.optString(it).take(64) }.filter { it.isNotBlank() }
            }?.take(MAX_DOCK_ROUTES)?.takeIf { it.isNotEmpty() } ?: current.dockRoutes,
            dockPosition = s.optInt("dockPosition", current.dockPosition).coerceIn(0, 2),
            examName = s.optString("examName", current.examName).take(120),
            examDateEpochDay = s.optLong("examDateEpochDay", current.examDateEpochDay),
            examQuestionsTarget = s.optInt("examQuestionsTarget", current.examQuestionsTarget).coerceIn(0, 200000),
            qotdDateEpochDay = s.optLong("qotdDateEpochDay", current.qotdDateEpochDay),
            qotdPack = s.optString("qotdPack", current.qotdPack).take(256),
            qotdQuestionId = s.optInt("qotdQuestionId", current.qotdQuestionId).coerceAtLeast(0),
            qotdStreak = s.optInt("qotdStreak", current.qotdStreak).coerceIn(0, 100000),
            qotdLastAnsweredEpochDay = s.optLong("qotdLastAnsweredEpochDay", current.qotdLastAnsweredEpochDay),
            qotdEnabled = s.optBoolean("qotdEnabled", current.qotdEnabled),
            qotdLastCorrect = s.optBoolean("qotdLastCorrect", current.qotdLastCorrect),
            qotdHistoryJson = s.optString("qotdHistoryJson", current.qotdHistoryJson).take(20000).ifBlank { current.qotdHistoryJson },
            doctordleEnabled = s.optBoolean("doctordleEnabled", current.doctordleEnabled),
            doctordleDateEpochDay = s.optLong("doctordleDateEpochDay", current.doctordleDateEpochDay),
            doctordleCaseId = s.optString("doctordleCaseId", current.doctordleCaseId).take(200),
            doctordleGuessesJson = s.optString("doctordleGuessesJson", current.doctordleGuessesJson).take(20000).ifBlank { current.doctordleGuessesJson },
            doctordleSolved = s.optBoolean("doctordleSolved", current.doctordleSolved),
            doctordleStreak = s.optInt("doctordleStreak", current.doctordleStreak).coerceIn(0, 100000),
            doctordleLastAnsweredEpochDay = s.optLong("doctordleLastAnsweredEpochDay", current.doctordleLastAnsweredEpochDay),
            doctordleHistoryJson = s.optString("doctordleHistoryJson", current.doctordleHistoryJson).take(80000).ifBlank { current.doctordleHistoryJson },
            examBankFolders = examBankFolders,
            examTemplate = examTemplate,
            examPlansJson = s.optString("examPlansJson", current.examPlansJson).take(20000).ifBlank { current.examPlansJson },
            activeExamPlanId = s.optString("activeExamPlanId", current.activeExamPlanId).take(120),
            debugLogging = false,
            aiConsent = false,
            aiModel = com.osler.app.data.AiClient.DEFAULT_MODEL.let { fallback ->
                s.optString("aiModel", fallback).take(120).trim().takeIf { AiClient.isValidModel(it) } ?: fallback
            },
            aiSystemPrompt = "",
            aiPromptsJson = runCatching {
                val raw = s.optString("aiPromptsJson", current.aiPromptsJson).take(MAX_AI_PROMPTS)
                val parsed = JSONArray(raw)
                val clean = ArrayList<JSONObject>()
                for (i in 0 until minOf(parsed.length(), AiPrompts.MAX_PROMPTS)) {
                    val o = parsed.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim().take(64)
                    val text = o.optString("text").trim().take(AiClient.MAX_PERSONA_CHARS)
                    if (id.isBlank() || text.isBlank()) continue
                    clean += JSONObject()
                        .put("id", id)
                        .put("name", o.optString("name").trim().take(AiPrompts.MAX_NAME).ifBlank { "Prompt" })
                        .put("text", text)
                }
                clean.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() } ?: current.aiPromptsJson
            }.getOrDefault(current.aiPromptsJson),
            aiActivePromptId = s.optString("aiActivePromptId", "default").take(64).ifBlank { "default" },
            aiShowSources = s.optBoolean("aiShowSources", current.aiShowSources),
            aiSuggestions = s.optBoolean("aiSuggestions", current.aiSuggestions),
            aiAllowImages = s.optBoolean("aiAllowImages", current.aiAllowImages),
            aiConcise = s.optBoolean("aiConcise", current.aiConcise),
            aiOnlineSources = s.optBoolean("aiOnlineSources", current.aiOnlineSources),
        )
    }

    /**
     * Writes a backup back into this device. Each pack in the file merges into that pack's local
     * study data; with [replace] the listed packs and AI chats are cleared first. Malformed
     * folders, keys and oversized collections are skipped. Returns how many packs and chats were
     * restored. Settings are applied separately by [restoreSettings] after this succeeds.
     */
    fun restore(context: Context, root: JSONObject, replace: Boolean = false): RestoreResult {
        // Reject tampered/truncated v2 files before a single preference is written.
        verifyIntegrity(root)
        val progress = ProgressStore(context)
        val study = StudyStore(context)
        val chats = AiChatStore(context)
        val oslerDb = OslerDb(context)
        val installed = PackStore(context).installedPacks().map { it.folderName }.toSet()
        val packs = root.optJSONArray("packs")

        // Phase 1 — parse and bound the entire file before touching device data. A malformed
        // later pack can therefore never leave earlier packs half-restored.
        val parsed = ArrayList<RestoredPack>(minOf(packs?.length() ?: 0, MAX_PACKS))
        for (i in 0 until minOf(packs?.length() ?: 0, MAX_PACKS)) {
            val pack = packs?.optJSONObject(i) ?: continue
            val folder = pack.optString("folder")
            // Only installed packs are accepted: a crafted file cannot invent prefs key namespaces.
            if (!FOLDER_KEY.matches(folder) || folder !in installed) continue

            val notesObj = pack.optJSONObject("notes")
            val notes = LinkedHashMap<String, String>()
            notesObj?.keys()?.forEach { key ->
                if (ITEM_KEY.matches(key) && notes.size < MAX_ITEMS) notes[key] = notesObj.optString(key)
            }
            val hlObj = pack.optJSONObject("highlights")
            val highlights = LinkedHashMap<String, Set<String>>()
            hlObj?.keys()?.forEach { key ->
                if (ITEM_KEY.matches(key) && highlights.size < MAX_ITEMS) {
                    highlights[key] = stringArray(hlObj.optJSONArray(key), MAX_MARK)
                }
            }
            parsed += RestoredPack(
                folder = folder,
                answered = intArray(pack.optJSONArray("answered")),
                correct = intArray(pack.optJSONArray("correct")),
                srs = intKeyMap(pack.optJSONObject("srs")),
                choices = intMap(pack.optJSONObject("choices")),
                bookmarks = stringArray(pack.optJSONArray("bookmarks"), MAX_KEY).toList(),
                notes = notes,
                highlights = highlights,
                lastDoc = pack.optInt("lastDoc", 0).takeIf { it > 0 },
                lastDocTitle = pack.optString("lastDocTitle").take(256),
            )
        }
        val parsedChats = parseAiChats(root)
        val parsedOslerDb = root.optJSONObject("oslerDb")
        if (parsed.isEmpty() && parsedChats.isEmpty() && parsedOslerDb == null) return RestoreResult()

        // Phase 2 — snapshot all stores, then apply every pack and the AI chat / Osler DB history.
        // If any commit throws, roll all stores back so the device never keeps a half-applied backup.
        val progressSnapshot = progress.captureState()
        val studySnapshot = study.captureState()
        val chatSnapshot = chats.exportAll()
        val oslerDbSnapshot = oslerDb.exportAll()
        try {
            parsed.forEach { p ->
                progress.restorePack(
                    pack = p.folder,
                    answered = p.answered,
                    correct = p.correct,
                    srs = p.srs,
                    choices = p.choices,
                    replace = replace,
                )
                study.restorePack(
                    pack = p.folder,
                    bookmarks = p.bookmarks,
                    notes = p.notes,
                    highlights = p.highlights,
                    lastDoc = p.lastDoc,
                    lastDocTitle = p.lastDocTitle,
                    replace = replace,
                )
            }
            if (parsedChats.isNotEmpty() || replace) {
                chats.restoreAll(parsedChats, replace)
            }
            if (parsedOslerDb != null || replace) {
                oslerDb.restoreAll(parsedOslerDb ?: org.json.JSONObject(), replace)
            }
        } catch (t: Throwable) {
            progress.restoreState(progressSnapshot)
            study.restoreState(studySnapshot)
            chats.restoreAll(chatSnapshot, replace = true)
            runCatching { oslerDb.restoreAll(oslerDbSnapshot, replace = true) }
            throw t
        }
        return RestoreResult(parsed.size, parsedChats.size)
    }

    /** Parses and bounds the AI chat history without touching the local chat DB. */
    private fun parseAiChats(root: JSONObject): List<AiChatThread> {
        val arr = root.optJSONArray("aiChats") ?: return emptyList()
        val out = ArrayList<AiChatThread>(minOf(arr.length(), MAX_AI_CHATS))
        for (i in 0 until minOf(arr.length(), MAX_AI_CHATS)) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").take(64)
            if (id.isBlank()) continue
            val msgsArr = o.optJSONArray("messages")
            val msgs = ArrayList<AiChatMessage>()
            if (msgsArr != null) {
                for (j in 0 until minOf(msgsArr.length(), MAX_AI_MESSAGES)) {
                    val m = msgsArr.optJSONObject(j) ?: continue
                    val text = m.optString("text").take(MAX_AI_TEXT)
                    if (text.isBlank()) continue
                    msgs += AiChatMessage(
                        id = m.optString("id").take(64).ifBlank { UUID.randomUUID().toString() },
                        role = if (m.optString("role") == "assistant") "assistant" else "user",
                        text = text,
                        at = m.optLong("at", 0L),
                    )
                }
            }
            out += AiChatThread(
                id = id,
                title = o.optString("title").take(80).ifBlank { "New chat" },
                folder = o.optString("folder").take(120),
                moduleTitle = o.optString("moduleTitle").take(120),
                createdAt = o.optLong("createdAt", 0L),
                updatedAt = o.optLong("updatedAt", 0L),
                messages = msgs,
            )
        }
        return out
    }

    /**
     * Accepts legacy v1 files as-is; for v2 files recomputes the SHA-256 over the document with
     * the `checksum` field removed. Throws [IllegalArgumentException] on an unknown version, a
     * missing checksum or a mismatch — the caller surfaces a single "could not restore" message.
     */
    private fun verifyIntegrity(root: JSONObject) {
        val format = root.optInt("backupFormat", 1)
        require(isSupportedFormat(format)) { "Unsupported backup format: $format" }
        if (format == FORMAT_VERSION) {
            val expected = root.optString("checksum")
            require(expected.isNotBlank()) { "Missing backup checksum" }
            val withoutChecksum = JSONObject(root.toString())
            withoutChecksum.remove("checksum")
            require(sha256(withoutChecksum.toString()) == expected) { "Backup checksum mismatch" }
        }
    }

    /** True for legacy v1 (no explicit field → 1) up to the current format. Pure, so it is testable. */
    internal fun isSupportedFormat(format: Int): Boolean = format in 1..FORMAT_VERSION

    /** Hex SHA-256 used by the backup integrity field; no Android dependency, so it is unit-testable. */
    internal fun sha256(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val hex = "0123456789abcdef"
        val out = StringBuilder(64)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            out.append(hex[v shr 4]).append(hex[v and 0x0f])
        }
        return out.toString()
    }

    private fun intArray(array: JSONArray?): Set<Int> {
        if (array == null) return emptySet()
        return (0 until minOf(array.length(), MAX_ITEMS)).mapNotNull {
            array.optInt(it, -1).takeIf { id -> id >= 0 }
        }.toSet()
    }

    private fun stringArray(array: JSONArray?, max: Int = MAX_KEY): Set<String> {
        if (array == null) return emptySet()
        return (0 until minOf(array.length(), MAX_ITEMS)).mapNotNull { i ->
            array.optString(i).take(max).takeIf { it.isNotBlank() }
        }.toSet()
    }

    private fun intKeyMap(obj: JSONObject?): Map<Int, String> {
        if (obj == null) return emptyMap()
        val out = mutableMapOf<Int, String>()
        obj.keys().forEach { key ->
            if (out.size >= MAX_ITEMS) return@forEach
            key.toIntOrNull()?.let { out[it] = obj.optString(key).take(MAX_MARK) }
        }
        return out
    }

    private fun intMap(obj: JSONObject?): Map<Int, Int> {
        if (obj == null) return emptyMap()
        val out = mutableMapOf<Int, Int>()
        obj.keys().forEach { key ->
            if (out.size >= MAX_ITEMS) return@forEach
            key.toIntOrNull()?.let { out[it] = obj.optInt(key) }
        }
        return out
    }
}
