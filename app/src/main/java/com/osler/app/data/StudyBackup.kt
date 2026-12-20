package com.osler.app.data

import android.content.Context
import com.osler.app.ui.theme.AppSettings
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a portable JSON snapshot of everything the learner has done on this device: settings,
 * answers and review schedules, bookmarks, notes, highlights and the last article read per pack.
 * The packs themselves are not copied — only the study data keyed by their install folder.
 */
object StudyBackup {

    fun build(context: Context, settings: AppSettings): JSONObject {
        val progress = ProgressStore(context)
        val study = StudyStore(context)
        val root = JSONObject()
        root.put("app", "Osler")
        root.put("version", com.osler.app.BuildConfig.VERSION_NAME)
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
            put("dockRoutes", org.json.JSONArray(settings.dockRoutes.take(64)))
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
            put("examBankFolders", settings.examBankFolders.take(2000))
            put("examTemplate", settings.examTemplate.take(64))
            put("examPlansJson", settings.examPlansJson.take(20000))
            put("activeExamPlanId", settings.activeExamPlanId.take(120))
            put("debugLogging", settings.debugLogging)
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
        return current.copy(
            mode = runCatching {com.osler.app.ui.theme.ThemeMode.valueOf(s.optString("mode"))}.getOrDefault(current.mode),
            accent = s.optInt("accent", current.accent),
            dynamicColor = s.optBoolean("dynamicColor", current.dynamicColor),
            haptics = s.optBoolean("haptics", current.haptics),
            reduceMotion = s.optBoolean("reduceMotion", current.reduceMotion),
            qbankStyle = s.optInt("qbankStyle", current.qbankStyle),
            iconStyle = s.optInt("iconStyle", current.iconStyle),
            readerTextSize = s.optInt("readerTextSize", current.readerTextSize),
            contentFont = s.optString("contentFont", current.contentFont).take(64),
            uiStyle = s.optInt("uiStyle", current.uiStyle),
            glass = s.optBoolean("glass", current.glass),
            dockRoutes = s.optJSONArray("dockRoutes")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it).take(64) }.filter { it.isNotBlank() }
            }?.take(16)?.takeIf { it.isNotEmpty() } ?: current.dockRoutes,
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
            examBankFolders = examBankFolders,
            examTemplate = examTemplate,
            examPlansJson = s.optString("examPlansJson", current.examPlansJson).take(20000).ifBlank { current.examPlansJson },
            activeExamPlanId = s.optString("activeExamPlanId", current.activeExamPlanId).take(120),
            debugLogging = s.optBoolean("debugLogging", current.debugLogging),
        )
    }

    /**
     * Writes a backup back into this device. Each pack in the file replaces that pack's local
     * study data when [replace] is set, otherwise it is merged. Returns how many packs were
     * restored.
     */
    fun restore(context: Context, root: JSONObject, replace: Boolean = true): Int {
        val progress = ProgressStore(context)
        val study = StudyStore(context)
        val packs = root.optJSONArray("packs") ?: return 0
        var restored = 0
        for (i in 0 until packs.length()) {
            val pack = packs.optJSONObject(i) ?: continue
            val folder = pack.optString("folder")
            if (folder.isBlank()) continue

            progress.restorePack(
                pack = folder,
                answered = intArray(pack.optJSONArray("answered")),
                correct = intArray(pack.optJSONArray("correct")),
                srs = stringMap(pack.optJSONObject("srs")),
                choices = intMap(pack.optJSONObject("choices")),
                replace = replace,
            )

            val notesObj = pack.optJSONObject("notes")
            val notes = mutableMapOf<String, String>()
            notesObj?.keys()?.forEach { key -> notes[key] = notesObj.optString(key) }
            val hlObj = pack.optJSONObject("highlights")
            val highlights = mutableMapOf<String, Set<String>>()
            hlObj?.keys()?.forEach { key -> highlights[key] = stringArray(hlObj.optJSONArray(key)) }

            study.restorePack(
                pack = folder,
                bookmarks = stringArray(pack.optJSONArray("bookmarks")).toList(),
                notes = notes,
                highlights = highlights,
                lastDoc = pack.optInt("lastDoc", 0).takeIf { it > 0 },
                lastDocTitle = pack.optString("lastDocTitle"),
                replace = replace,
            )
            restored++
        }
        return restored
    }

    private fun intArray(array: JSONArray?): Set<Int> {
        if (array == null) return emptySet()
        return (0 until array.length()).mapNotNull { array.optInt(it, -1).takeIf { id -> id >= 0 } }.toSet()
    }

    private fun stringArray(array: JSONArray?): Set<String> {
        if (array == null) return emptySet()
        return (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotBlank() } }.toSet()
    }

    private fun stringMap(obj: JSONObject?): Map<Int, String> {
        if (obj == null) return emptyMap()
        val out = mutableMapOf<Int, String>()
        obj.keys().forEach { key -> key.toIntOrNull()?.let { out[it] = obj.optString(key) } }
        return out
    }

    private fun intMap(obj: JSONObject?): Map<Int, Int> {
        if (obj == null) return emptyMap()
        val out = mutableMapOf<Int, Int>()
        obj.keys().forEach { key -> key.toIntOrNull()?.let { out[it] = obj.optInt(key) } }
        return out
    }
}
