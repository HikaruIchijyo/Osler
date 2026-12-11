package com.osler.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream

/**
 * User-imported content fonts. Copies `.ttf`/`.otf` files into the app's private storage so the
 * reader and question text can use them; the app chrome keeps the bundled interface fonts.
 */
object FontStore {

    private val EXTENSIONS = setOf("ttf", "otf")
    private const val DIR = "fonts"

    fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    fun list(context: Context): List<String> = dir(context).listFiles()
        ?.filter { it.isFile && it.extension.lowercase() in EXTENSIONS }
        ?.map { it.name }
        ?.sorted()
        .orEmpty()

    fun file(context: Context, name: String): File = File(dir(context), name)

    /** Copies the picked document in and returns its stored name, or null when it is not a font. */
    fun import(context: Context, uri: Uri): String? {
        val picked = displayName(context, uri) ?: "font.ttf"
        val ext = picked.substringAfterLast('.', "").lowercase()
        if (ext !in EXTENSIONS) return null
        val stem = picked.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9 _-]"), "_").trim().take(48).ifBlank { "font" }
        var target = File(dir(context), "$stem.$ext")
        var n = 2
        while (target.exists()) target = File(dir(context), "$stem ($n).$ext").also { n++ }
        return try {
            var copied = false
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
                copied = true
            }
            if (copied && looksLikeFont(target)) {
                target.name
            } else {
                target.delete()
                null
            }
        } catch (_: Throwable) {
            target.delete()
            null
        }
    }

    /** Returns true when the active font file disappeared (so the caller can fall back). */
    fun delete(context: Context, name: String): Boolean {
        val file = file(context, name)
        val wasThere = file.exists()
        runCatching { file.delete() }
        return wasThere
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Cheap sanity check: sfnt scaler tags, so a renamed image or text file cannot be imported. */
    private fun looksLikeFont(file: File): Boolean = runCatching {
        if (file.length() < 1024) return false
        val head = ByteArray(4)
        file.inputStream().use { it.readFully(head) }
        val tag = String(head, Charsets.US_ASCII)
        tag == "OTTO" || tag == "true" || tag == "ttcf" || (head[0].toInt() == 0 && head[1].toInt() == 1)
    }.getOrDefault(false)

    private fun InputStream.readFully(target: ByteArray) {
        var off = 0
        while (off < target.size) {
            val n = read(target, off, target.size - off)
            if (n <= 0) break
            off += n
        }
    }
}
