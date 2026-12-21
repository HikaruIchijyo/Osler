package com.osler.app.data

import android.content.SharedPreferences

/**
 * Captures and restores a whole SharedPreferences file so a multi-store operation can be rolled
 * back as one unit. Used by backup restore: if applying one pack fails after earlier packs were
 * already committed, all stores are put back to their pre-restore state rather than leaving the
 * device with a half-applied backup.
 *
 * SharedPreferences stores only String, Set<String>, Int, Long, Boolean and Float; every value is
 * copied by value (the Set is copied defensively) so later edits cannot mutate a captured snapshot.
 */
internal object PrefsSnapshot {

    fun capture(prefs: SharedPreferences): Map<String, Any?> = HashMap(prefs.all)

    /** Returns false only if the device could not persist the rollback — caller should surface it. */
    fun restore(prefs: SharedPreferences, snapshot: Map<String, Any?>): Boolean {
        val edit = prefs.edit().clear()
        snapshot.forEach { (key, value) ->
            when (value) {
                is String -> edit.putString(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Float -> edit.putFloat(key, value)
            }
        }
        return edit.commit()
    }
}
