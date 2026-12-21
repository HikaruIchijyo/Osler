package com.osler.app.data

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

enum class LogLevel { DEBUG, INFO, WARN, ERROR }

data class LogEntry(
    val epochMs: Long = System.currentTimeMillis(),
    val level: LogLevel = LogLevel.INFO,
    val tag: String = "",
    val message: String = "",
    val detail: String = "",
) {
    fun timeText(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(epochMs))
    fun dateTimeText(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(epochMs))
    fun line(): String = buildString {
        append(dateTimeText())
        append(" ")
        append(level.name.padEnd(5))
        append(" [")
        append(tag)
        append("] ")
        append(message)
        if (detail.isNotBlank()) {
            append(" | ")
            append(detail.replace('\n', ' '))
        }
    }
}

/** In-memory app log. Debug/info entries are recorded only when debug logging is enabled. */
object AppLog {
    private const val MAX = 2000
    private val entries = CopyOnWriteArrayList<LogEntry>()
    private val debugEnabled = AtomicBoolean(false)

    fun setDebugEnabled(enabled: Boolean) { debugEnabled.set(enabled) }
    fun isDebugEnabled(): Boolean = debugEnabled.get()

    fun d(tag: String, message: String, detail: String = "", tr: Throwable? = null) =
        log(LogLevel.DEBUG, tag, message, detail, tr)

    fun i(tag: String, message: String, detail: String = "", tr: Throwable? = null) =
        log(LogLevel.INFO, tag, message, detail, tr)

    fun w(tag: String, message: String, detail: String = "", tr: Throwable? = null) =
        log(LogLevel.WARN, tag, message, detail, tr)

    fun e(tag: String, message: String, detail: String = "", tr: Throwable? = null) =
        log(LogLevel.ERROR, tag, message, detail, tr)

    fun log(level: LogLevel, tag: String, message: String, detail: String = "", tr: Throwable? = null) {
        // Verbose diagnostics (DEBUG and INFO) may contain study content, file names and URLs.
        // Record them only when the user explicitly enables debug logging; WARN/ERROR stay on
        // so real failures remain diagnosable.
        if (!debugEnabled.get() && (level == LogLevel.DEBUG || level == LogLevel.INFO)) return
        val fullDetail = when {
            tr == null -> detail
            detail.isBlank() -> tr.stackTraceToString().lineSequence().take(8).joinToString(" | ")
            else -> detail + " | " + tr.stackTraceToString().lineSequence().take(6).joinToString(" | ")
        }
        val entry = LogEntry(level = level, tag = tag.take(24), message = message.take(500), detail = fullDetail.take(1200))
        entries += entry
        while (entries.size > MAX) entries.removeAt(0)
        val androidMsg = if (entry.detail.isBlank()) entry.message else "${entry.message} (${entry.detail})"
        when (level) {
            LogLevel.DEBUG -> Log.d("Osler/$tag", androidMsg)
            LogLevel.INFO -> Log.i("Osler/$tag", androidMsg)
            LogLevel.WARN -> Log.w("Osler/$tag", androidMsg)
            LogLevel.ERROR -> Log.e("Osler/$tag", androidMsg, tr)
        }
    }

    fun snapshot(): List<LogEntry> = entries.toList()

    fun clear() { entries.clear() }

    fun asText(filter: LogLevel? = null): String {
        val list = snapshot().filter { filter == null || it.level == filter }
        return buildString {
            appendLine("Osler logs")
            appendLine("generated=${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
            appendLine("count=${list.size} debugEnabled=${debugEnabled.get()}")
            appendLine()
            list.forEach { appendLine(it.line()) }
        }
    }

    fun writeToCache(context: Context, filter: LogLevel? = null): File {
        val dir = File(context.cacheDir, "shared/logs").apply { mkdirs() }
        val name = "osler-logs-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val file = File(dir, name)
        file.writeText(asText(filter))
        return file
    }
}
