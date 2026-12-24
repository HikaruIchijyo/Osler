package com.osler.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.osler.app.ui.theme.AppSettings
import com.osler.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.settingsDataStore by preferencesDataStore(name = "osler_settings")

/** Persists [AppSettings] (theme mode, accent, haptics, motion) on device. */
class SettingsStore(context: Context) {

    private val app = context.applicationContext
    private val mutex = Mutex()

    private object Keys {
        val mode = stringPreferencesKey("theme_mode")
        val accent = intPreferencesKey("accent")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val haptics = booleanPreferencesKey("haptics")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val qbankStyle = intPreferencesKey("qbank_style")
        val iconStyle = intPreferencesKey("icon_style")
        val glass = booleanPreferencesKey("glass")
        val uiStyle = intPreferencesKey("ui_style")
        val readerTextSize = intPreferencesKey("reader_text_size")
        val packIcons = booleanPreferencesKey("pack_icons")
        val showHighlightChip = booleanPreferencesKey("show_highlight_chip")
        val contentFont = stringPreferencesKey("content_font")
        val updateSnooze = longPreferencesKey("update_snooze")
        val dockRoutes = stringPreferencesKey("dock_routes")
        val dockPosition = intPreferencesKey("dock_position")
        val examName = stringPreferencesKey("exam_name")
        val examDateEpochDay = longPreferencesKey("exam_date_epoch_day")
        val examQuestionsTarget = intPreferencesKey("exam_questions_target")
        val qotdEnabled = booleanPreferencesKey("qotd_enabled")
        val qotdDateEpochDay = longPreferencesKey("qotd_date_epoch_day")
        val qotdPack = stringPreferencesKey("qotd_pack")
        val qotdQuestionId = intPreferencesKey("qotd_question_id")
        val qotdStreak = intPreferencesKey("qotd_streak")
        val qotdLastAnsweredEpochDay = longPreferencesKey("qotd_last_answered_epoch_day")
        val qotdLastCorrect = booleanPreferencesKey("qotd_last_correct")
        val qotdHistoryJson = stringPreferencesKey("qotd_history_json")
        val qotdSeenResetEpochDay = longPreferencesKey("qotd_seen_reset_epoch_day")
        val doctordleEnabled = booleanPreferencesKey("doctordle_enabled")
        val doctordleDateEpochDay = longPreferencesKey("doctordle_date_epoch_day")
        val doctordleCaseId = stringPreferencesKey("doctordle_case_id")
        val doctordleGuessesJson = stringPreferencesKey("doctordle_guesses_json")
        val doctordleSolved = booleanPreferencesKey("doctordle_solved")
        val doctordleStreak = intPreferencesKey("doctordle_streak")
        val doctordleLastAnsweredEpochDay = longPreferencesKey("doctordle_last_answered_epoch_day")
        val doctordleHistoryJson = stringPreferencesKey("doctordle_history_json")
        val doctordlePracticeCaseId = stringPreferencesKey("doctordle_practice_case_id")
        val doctordlePracticeGuessesJson = stringPreferencesKey("doctordle_practice_guesses_json")
        val doctordlePracticeSolved = booleanPreferencesKey("doctordle_practice_solved")
        val doctordlePracticeAnswered = booleanPreferencesKey("doctordle_practice_answered")
        val doctordlePracticeSeenJson = stringPreferencesKey("doctordle_practice_seen_json")
        val homeLayoutJson = stringPreferencesKey("home_layout_json")
        val examBankFolders = stringPreferencesKey("exam_bank_folders")
        val examTemplate = stringPreferencesKey("exam_template")
        val examPlansJson = stringPreferencesKey("exam_plans_json")
        val activeExamPlanId = stringPreferencesKey("active_exam_plan_id")
        val debugLogging = booleanPreferencesKey("debug_logging")
        val aiConsent = booleanPreferencesKey("ai_consent")
        val aiModel = stringPreferencesKey("ai_model")
        val aiSystemPrompt = stringPreferencesKey("ai_system_prompt")
        val aiPromptsJson = stringPreferencesKey("ai_prompts_json")
        val aiActivePromptId = stringPreferencesKey("ai_active_prompt_id")
        val aiShowSources = booleanPreferencesKey("ai_show_sources")
        val aiSuggestions = booleanPreferencesKey("ai_suggestions")
        val aiAllowImages = booleanPreferencesKey("ai_allow_images")
        val aiConcise = booleanPreferencesKey("ai_concise")
        val aiOnlineSources = booleanPreferencesKey("ai_online_sources")
    }

    val settings: Flow<AppSettings> = app.settingsDataStore.data
        .catch { emit(emptyPreferences()) }
        .map { p ->
            AppSettings(
                mode = runCatching { ThemeMode.valueOf(p[Keys.mode] ?: "") }.getOrDefault(ThemeMode.System),
                accent = p[Keys.accent] ?: 8,
                dynamicColor = p[Keys.dynamicColor] ?: false,
                haptics = p[Keys.haptics] ?: true,
                reduceMotion = p[Keys.reduceMotion] ?: false,
                qbankStyle = p[Keys.qbankStyle] ?: 0,
                iconStyle = p[Keys.iconStyle] ?: 0,
                glass = p[Keys.glass] ?: true,
                uiStyle = p[Keys.uiStyle] ?: 1,
                readerTextSize = p[Keys.readerTextSize] ?: 0,
                packIcons = p[Keys.packIcons] ?: false,
                showHighlightChip = p[Keys.showHighlightChip] ?: true,
                contentFont = p[Keys.contentFont] ?: "",
                updateSnoozeUntil = p[Keys.updateSnooze] ?: 0L,
                dockRoutes = p[Keys.dockRoutes]?.split(",")?.filter { it.isNotBlank() } ?: com.osler.app.ui.components.DockDefault,
                dockPosition = p[Keys.dockPosition] ?: 0,
                examName = p[Keys.examName] ?: "",
                examDateEpochDay = p[Keys.examDateEpochDay] ?: -1L,
                examQuestionsTarget = (p[Keys.examQuestionsTarget] ?: 0).coerceAtLeast(0),
                qotdEnabled = p[Keys.qotdEnabled] ?: true,
                qotdDateEpochDay = p[Keys.qotdDateEpochDay] ?: -1L,
                qotdPack = p[Keys.qotdPack] ?: "",
                qotdQuestionId = p[Keys.qotdQuestionId] ?: -1,
                qotdStreak = (p[Keys.qotdStreak] ?: 0).coerceAtLeast(0),
                qotdLastAnsweredEpochDay = p[Keys.qotdLastAnsweredEpochDay] ?: -1L,
                qotdLastCorrect = p[Keys.qotdLastCorrect] ?: false,
                qotdHistoryJson = p[Keys.qotdHistoryJson] ?: "{}",
                qotdSeenResetEpochDay = p[Keys.qotdSeenResetEpochDay] ?: -1L,
                doctordleEnabled = p[Keys.doctordleEnabled] ?: true,
                doctordleDateEpochDay = p[Keys.doctordleDateEpochDay] ?: -1L,
                doctordleCaseId = p[Keys.doctordleCaseId] ?: "",
                doctordleGuessesJson = p[Keys.doctordleGuessesJson] ?: "[]",
                doctordleSolved = p[Keys.doctordleSolved] ?: false,
                doctordleStreak = (p[Keys.doctordleStreak] ?: 0).coerceAtLeast(0),
                doctordleLastAnsweredEpochDay = p[Keys.doctordleLastAnsweredEpochDay] ?: -1L,
                doctordleHistoryJson = p[Keys.doctordleHistoryJson] ?: "{}",
                doctordlePracticeCaseId = p[Keys.doctordlePracticeCaseId] ?: "",
                doctordlePracticeGuessesJson = p[Keys.doctordlePracticeGuessesJson] ?: "[]",
                doctordlePracticeSolved = p[Keys.doctordlePracticeSolved] ?: false,
                doctordlePracticeAnswered = p[Keys.doctordlePracticeAnswered] ?: false,
                doctordlePracticeSeenJson = p[Keys.doctordlePracticeSeenJson] ?: "[]",
                homeLayoutJson = p[Keys.homeLayoutJson] ?: "",
                examBankFolders = p[Keys.examBankFolders] ?: "",
                examTemplate = p[Keys.examTemplate] ?: "",
                examPlansJson = p[Keys.examPlansJson] ?: "[]",
                activeExamPlanId = p[Keys.activeExamPlanId] ?: "",
                debugLogging = p[Keys.debugLogging] ?: false,
                aiConsent = p[Keys.aiConsent] ?: false,
                aiModel = p[Keys.aiModel] ?: "gemini-2.5-flash",
                aiSystemPrompt = p[Keys.aiSystemPrompt] ?: "",
                aiPromptsJson = p[Keys.aiPromptsJson] ?: "[]",
                aiActivePromptId = p[Keys.aiActivePromptId] ?: "default",
                aiShowSources = p[Keys.aiShowSources] ?: true,
                aiSuggestions = p[Keys.aiSuggestions] ?: true,
                aiAllowImages = p[Keys.aiAllowImages] ?: false,
                aiConcise = p[Keys.aiConcise] ?: false,
                aiOnlineSources = p[Keys.aiOnlineSources] ?: false,
            )
        }

    /** Atomic read-modify-write to avoid cross-screen stale overwrites. */
    suspend fun update(transform: (AppSettings) -> AppSettings) {
        mutex.withLock {
            val current = settings.first()
            update(transform(current))
        }
    }

    suspend fun update(settings: AppSettings) {
        app.settingsDataStore.edit { p ->
            p[Keys.mode] = settings.mode.name
            p[Keys.accent] = settings.accent
            p[Keys.dynamicColor] = settings.dynamicColor
            p[Keys.haptics] = settings.haptics
            p[Keys.reduceMotion] = settings.reduceMotion
            p[Keys.qbankStyle] = settings.qbankStyle
            p[Keys.iconStyle] = settings.iconStyle
            p[Keys.glass] = settings.glass
            p[Keys.uiStyle] = settings.uiStyle
            p[Keys.readerTextSize] = settings.readerTextSize
            p[Keys.packIcons] = settings.packIcons
            p[Keys.showHighlightChip] = settings.showHighlightChip
            p[Keys.contentFont] = settings.contentFont
            p[Keys.updateSnooze] = settings.updateSnoozeUntil
            p[Keys.dockRoutes] = settings.dockRoutes.joinToString(",")
            p[Keys.dockPosition] = settings.dockPosition
            p[Keys.examName] = settings.examName
            p[Keys.examDateEpochDay] = settings.examDateEpochDay
            p[Keys.examQuestionsTarget] = settings.examQuestionsTarget.coerceAtLeast(0)
            p[Keys.qotdEnabled] = settings.qotdEnabled
            p[Keys.qotdDateEpochDay] = settings.qotdDateEpochDay
            p[Keys.qotdPack] = settings.qotdPack
            p[Keys.qotdQuestionId] = settings.qotdQuestionId
            p[Keys.qotdStreak] = settings.qotdStreak.coerceAtLeast(0)
            p[Keys.qotdLastAnsweredEpochDay] = settings.qotdLastAnsweredEpochDay
            p[Keys.qotdLastCorrect] = settings.qotdLastCorrect
            p[Keys.qotdHistoryJson] = settings.qotdHistoryJson
            p[Keys.qotdSeenResetEpochDay] = settings.qotdSeenResetEpochDay
            p[Keys.doctordleEnabled] = settings.doctordleEnabled
            p[Keys.doctordleDateEpochDay] = settings.doctordleDateEpochDay
            p[Keys.doctordleCaseId] = settings.doctordleCaseId
            p[Keys.doctordleGuessesJson] = settings.doctordleGuessesJson
            p[Keys.doctordleSolved] = settings.doctordleSolved
            p[Keys.doctordleStreak] = settings.doctordleStreak.coerceAtLeast(0)
            p[Keys.doctordleLastAnsweredEpochDay] = settings.doctordleLastAnsweredEpochDay
            p[Keys.doctordleHistoryJson] = settings.doctordleHistoryJson
            p[Keys.doctordlePracticeCaseId] = settings.doctordlePracticeCaseId
            p[Keys.doctordlePracticeGuessesJson] = settings.doctordlePracticeGuessesJson
            p[Keys.doctordlePracticeSolved] = settings.doctordlePracticeSolved
            p[Keys.doctordlePracticeAnswered] = settings.doctordlePracticeAnswered
            p[Keys.doctordlePracticeSeenJson] = settings.doctordlePracticeSeenJson
            p[Keys.homeLayoutJson] = settings.homeLayoutJson
            p[Keys.examBankFolders] = settings.examBankFolders
            p[Keys.examTemplate] = settings.examTemplate
            p[Keys.examPlansJson] = settings.examPlansJson
            p[Keys.activeExamPlanId] = settings.activeExamPlanId
            p[Keys.debugLogging] = settings.debugLogging
            p[Keys.aiConsent] = settings.aiConsent
            p[Keys.aiModel] = settings.aiModel
            p[Keys.aiSystemPrompt] = settings.aiSystemPrompt
            p[Keys.aiPromptsJson] = settings.aiPromptsJson
            p[Keys.aiActivePromptId] = settings.aiActivePromptId
            p[Keys.aiShowSources] = settings.aiShowSources
            p[Keys.aiSuggestions] = settings.aiSuggestions
            p[Keys.aiAllowImages] = settings.aiAllowImages
            p[Keys.aiConcise] = settings.aiConcise
            p[Keys.aiOnlineSources] = settings.aiOnlineSources
        }
    }
}
