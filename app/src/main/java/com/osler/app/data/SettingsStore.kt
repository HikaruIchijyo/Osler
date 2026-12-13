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
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "osler_settings")

/** Persists [AppSettings] (theme mode, accent, haptics, motion) on device. */
class SettingsStore(context: Context) {

    private val app = context.applicationContext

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
        val contentFont = stringPreferencesKey("content_font")
        val updateSnooze = longPreferencesKey("update_snooze")
        val dockRoutes = stringPreferencesKey("dock_routes")
        val dockPosition = intPreferencesKey("dock_position")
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
                contentFont = p[Keys.contentFont] ?: "",
                updateSnoozeUntil = p[Keys.updateSnooze] ?: 0L,
                dockRoutes = p[Keys.dockRoutes]?.split(",")?.filter { it.isNotBlank() } ?: com.osler.app.ui.components.DockDefault,
                dockPosition = p[Keys.dockPosition] ?: 0,
            )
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
            p[Keys.contentFont] = settings.contentFont
            p[Keys.updateSnooze] = settings.updateSnoozeUntil
            p[Keys.dockRoutes] = settings.dockRoutes.joinToString(",")
            p[Keys.dockPosition] = settings.dockPosition
        }
    }
}
