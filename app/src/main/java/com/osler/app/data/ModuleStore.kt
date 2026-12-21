package com.osler.app.data

import android.content.Context

/** Which installed modules (packs) are switched on. Disabled packs stay installed but hidden. */
class ModuleStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("osler_modules", Context.MODE_PRIVATE)

    fun disabled(): Set<String> = prefs.getStringSet("disabled", null)?.toSet() ?: emptySet()

    fun isEnabled(folder: String): Boolean = folder !in disabled()

    fun setEnabled(folder: String, enabled: Boolean) {
        val next = disabled().toMutableSet()
        if (enabled) next -= folder else next += folder
        // commit(): a visibility choice must not be lost to an immediate process kill.
        prefs.edit().putStringSet("disabled", next).commit()
    }

    fun clear() = prefs.edit().remove("disabled").commit()
}
