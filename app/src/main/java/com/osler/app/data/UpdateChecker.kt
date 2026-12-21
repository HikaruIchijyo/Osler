package com.osler.app.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** A newer GitHub release than the one installed. */
data class UpdateInfo(val version: String, val url: String)

/**
 * Asks GitHub for the latest release tag and compares it with the installed version. Osler only
 * needs this for the About card: no download, no install, no telemetry. Any failure (offline,
 * rate limit, malformed JSON) simply returns null.
 */
object UpdateChecker {

    private const val RELEASES = "https://api.github.com/repos/HikaruIchijyo/Osler/releases/latest"

    fun latest(currentVersion: String): UpdateInfo? {
        val conn = try {
            val u = URL(RELEASES)
            if (u.protocol.lowercase() != "https" || u.host.lowercase() != "api.github.com") return null
            (u.openConnection() as HttpsURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Osler/$currentVersion")
            }
        } catch (_: Throwable) {
            return null
        }
        return try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) return null
            val body = conn.inputStream.bufferedReader().use { it.readText().take(64_000) }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim().removePrefix("v").removePrefix("V")
            if (tag.isBlank() || !isNewer(tag, currentVersion)) return null
            // The release JSON is remote data: never hand an arbitrary URL to the browser.
            // Only links inside this project's GitHub release pages are allowed; anything else
            // falls back to the canonical releases page.
            val rawUrl = json.optString("html_url")
            val url = if (rawUrl.startsWith("https://github.com/HikaruIchijyo/Osler/")) rawUrl
            else "https://github.com/HikaruIchijyo/Osler/releases"
            UpdateInfo(tag, url)
        } catch (_: Throwable) {
            null
        } finally {
            conn.disconnect()
        }
    }

    /** Numeric, dot-separated comparison: 1.10.0 is newer than 1.9.2. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.split('.', '-', '+', ' ')
            .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
