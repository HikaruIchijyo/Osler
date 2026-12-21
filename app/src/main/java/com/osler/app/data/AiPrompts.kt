package com.osler.app.data

import com.osler.app.ui.theme.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A named, selectable instruction/persona for the AI assistant. Text is not a secret. */
data class AiPrompt(val id: String, val name: String, val text: String)

object AiPrompts {
    const val DEFAULT_ID = "default"
    const val DEFAULT_NAME = "Osler default"
    const val MAX_NAME = 48
    const val MAX_PROMPTS = 12

    fun default(): AiPrompt = AiPrompt(DEFAULT_ID, DEFAULT_NAME, AiClient.DEFAULT_PERSONA)

    /**
     * Prompts available to the user. Always includes the built-in default (first) so it can be
     * selected/viewed/reset even after edits. Migrates the legacy single [AppSettings.aiSystemPrompt].
     */
    fun list(settings: AppSettings): List<AiPrompt> {
        val parsed = parse(settings.aiPromptsJson)
        val base = if (parsed.isNotEmpty()) parsed else migrateLegacy(settings.aiSystemPrompt)
        val out = ArrayList<AiPrompt>(base.size + 1)
        val def = base.firstOrNull { it.id == DEFAULT_ID }?.copy(name = DEFAULT_NAME)
            ?: default()
        out += def
        base.filter { it.id != DEFAULT_ID }.forEach { out += it }
        return out.take(MAX_PROMPTS)
    }

    fun active(settings: AppSettings): AiPrompt {
        val all = list(settings)
        return all.firstOrNull { it.id == settings.aiActivePromptId } ?: all.first()
    }

    fun activeText(settings: AppSettings): String = active(settings).text

    fun encode(prompts: List<AiPrompt>): String {
        val arr = JSONArray()
        prompts.take(MAX_PROMPTS).forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id.take(64))
                    .put("name", p.name.trim().take(MAX_NAME).ifBlank { "Prompt" })
                    .put("text", AiContext.clip(p.text, AiClient.MAX_PERSONA_CHARS)),
            )
        }
        return arr.toString()
    }

    fun upsert(settings: AppSettings, prompt: AiPrompt): AppSettings {
        val all = list(settings).toMutableList()
        val idx = all.indexOfFirst { it.id == prompt.id }
        val clean = prompt.copy(
            name = prompt.name.trim().take(MAX_NAME).ifBlank { "Prompt" },
            text = AiContext.clip(prompt.text.trim(), AiClient.MAX_PERSONA_CHARS)
                .ifBlank { AiClient.DEFAULT_PERSONA },
        )
        if (idx >= 0) all[idx] = clean else all += clean
        return settings.copy(aiPromptsJson = encode(all), aiActivePromptId = clean.id)
    }

    fun delete(settings: AppSettings, id: String): AppSettings {
        if (id == DEFAULT_ID) return resetDefault(settings)
        val all = list(settings).filter { it.id != id }
        val next = all.ifEmpty { listOf(default()) }
        val activeId = if (settings.aiActivePromptId == id) DEFAULT_ID else settings.aiActivePromptId
        return settings.copy(aiPromptsJson = encode(next), aiActivePromptId = activeId)
    }

    fun resetDefault(settings: AppSettings): AppSettings =
        upsert(settings.copy(aiActivePromptId = DEFAULT_ID), default())

    fun newPrompt(name: String = "New prompt", text: String = AiClient.DEFAULT_PERSONA): AiPrompt =
        AiPrompt("p_" + UUID.randomUUID().toString().take(8), name, text)

    private fun migrateLegacy(legacy: String): List<AiPrompt> {
        val t = legacy.trim()
        if (t.isBlank() || t == AiClient.DEFAULT_PERSONA) return listOf(default())
        return listOf(default(), AiPrompt("custom", "Custom", AiContext.clip(t, AiClient.MAX_PERSONA_CHARS)))
    }

    private fun parse(json: String): List<AiPrompt> {
        if (json.isBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim().take(64)
                    val text = o.optString("text").trim()
                    if (id.isBlank() || text.isBlank()) continue
                    val name = o.optString("name").trim().take(MAX_NAME).ifBlank { "Prompt" }
                    add(AiPrompt(id, name, AiContext.clip(text, AiClient.MAX_PERSONA_CHARS)))
                }
            }
        }.getOrDefault(emptyList())
    }
}
