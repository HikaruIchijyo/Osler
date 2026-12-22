package com.osler.app.data

import org.json.JSONArray
import org.json.JSONObject

data class HomeSection(val id: String, val visible: Boolean)

object HomeLayout {
    const val VERSION = 1
    const val TODAY = "today"
    const val PROGRESS = "progress"
    const val CATEGORIES = "categories"
    const val CONTINUE = "continue"

    val default: List<HomeSection> = listOf(
        HomeSection(TODAY, true),
        HomeSection(PROGRESS, true),
        HomeSection(CONTINUE, true),
        HomeSection(CATEGORIES, false),
    )

    fun parse(json: String?): List<HomeSection> {
        if (json.isNullOrBlank()) return default
        return runCatching {
            val obj = JSONObject(json)
            if (obj.optInt("v", 0) != VERSION) return default
            val arr = obj.optJSONArray("sections") ?: return default
            val seen = linkedSetOf<String>()
            val out = mutableListOf<HomeSection>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id !in setOf(TODAY, PROGRESS, CATEGORIES, CONTINUE)) continue
                if (!seen.add(id)) continue
                out += HomeSection(id, o.optBoolean("visible", true))
            }
            // append any missing ids with defaults
            for (d in default) if (d.id !in seen) out += d
            out.ifEmpty { default }
        }.getOrDefault(default)
    }

    fun serialize(sections: List<HomeSection>): String {
        val arr = JSONArray()
        val seen = mutableSetOf<String>()
        for (s in sections) {
            if (s.id !in setOf(TODAY, PROGRESS, CATEGORIES, CONTINUE)) continue
            if (!seen.add(s.id)) continue
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("visible", s.visible)
            })
        }
        for (d in default) if (d.id !in seen) {
            arr.put(JSONObject().apply { put("id", d.id); put("visible", d.visible) })
        }
        return JSONObject().apply {
            put("v", VERSION)
            put("sections", arr)
        }.toString()
    }
}
