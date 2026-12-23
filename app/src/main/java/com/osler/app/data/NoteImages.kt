package com.osler.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Images in notes are stored inline as bounded JPEG data URLs wrapped in a short token. That keeps
 * a note self-contained: the same string travels through SharedPreferences and JSON backups, so a
 * restore on another device brings the pictures with it. Nothing here interprets HTML or markup.
 */
private const val DATA_URL = "data:image/jpeg;base64,"
private const val TOKEN_START = "[[osler-img:"
private const val TOKEN_END = "]]"

/** Hard limits. A note holds at most six pictures, each a re-encoded JPEG within this byte cap. */
const val NOTE_IMAGE_MAX_BYTES = 700_000
const val NOTE_IMAGE_MAX_COUNT = 6
private const val NOTE_IMAGE_MAX_DIMENSION = 1280
private const val NOTE_MAX_CHARS = 1_200_000
private const val SOURCE_MAX_BYTES = 12 * 1024 * 1024

private fun wrap(dataUrl: String): String = TOKEN_START + dataUrl + TOKEN_END

/** One piece of a note: ordinary text or one validated inline image. */
sealed class NoteSegment {
    data class Text(val text: String) : NoteSegment()
    data class Image(val dataUrl: String) : NoteSegment()
}

/** Splits a note on well-formed image tokens. Malformed tokens stay visible as plain text. */
fun noteSegments(text: String): List<NoteSegment> {
    val out = mutableListOf<NoteSegment>()
    var cursor = 0
    while (true) {
        val start = text.indexOf(TOKEN_START, cursor)
        if (start < 0) break
        val end = text.indexOf(TOKEN_END, start + TOKEN_START.length)
        if (end < 0) break
        val payload = text.substring(start + TOKEN_START.length, end)
        if (payload.startsWith(DATA_URL) && payload.length <= DATA_URL.length + NOTE_IMAGE_MAX_BYTES * 4 / 3 + 8) {
            if (start > cursor) out += NoteSegment.Text(text.substring(cursor, start))
            out += NoteSegment.Image(payload)
            cursor = end + TOKEN_END.length
        } else {
            // Not a usable image: advance past the marker only, leaving the rest as text.
            cursor = start + TOKEN_START.length
        }
    }
    if (cursor < text.length) out += NoteSegment.Text(text.substring(cursor))
    return out
}

/** Text with image tokens removed, for display and search. */
fun notePlainText(text: String): String =
    noteSegments(text).filterIsInstance<NoteSegment.Text>().joinToString("").trim()

/** The validated image data URLs in a note, in order. */
fun noteImages(text: String): List<String> =
    noteSegments(text).filterIsInstance<NoteSegment.Image>().map { it.dataUrl }

/** The text shown in an editor: image tokens are hidden, the pictures stay in the stored note. */
fun noteEditorText(full: String): String =
    noteSegments(full).filterIsInstance<NoteSegment.Text>().joinToString("")

/** Edits the text of a note while keeping every picture that was already attached to it. */
fun noteEdited(plain: String, previousFull: String): String =
    composeNote(plain, noteImages(previousFull), trimText = false)

/** Accepts a pasted data URL (or one already wrapped in a token); anything else is rejected. */
fun noteImageFromText(text: String): String? {
    val t = text.trim()
    if (t.startsWith(DATA_URL) && t.length <= DATA_URL.length + NOTE_IMAGE_MAX_BYTES * 4 / 3 + 8) return t
    if (t.startsWith(TOKEN_START) && t.endsWith(TOKEN_END)) return noteImages(t).firstOrNull()
    return null
}

/** Rebuilds a note from editable plain text and the pictures kept alongside it. */
fun composeNote(plain: String, images: List<String>, trimText: Boolean = true): String {
    val kept = if (trimText) plain.trim() else plain
    val out = buildString {
        append(kept)
        images.take(NOTE_IMAGE_MAX_COUNT).forEach { url ->
            if (isNotEmpty()) append('\n')
            append(wrap(url))
        }
    }
    return sanitizeNoteText(out, trim = trimText)
}

/**
 * Defence in depth for user input and restored backups: keep only valid, bounded image tokens,
 * cap how many a note may hold, and cap total length so a malicious backup cannot blow up prefs.
 */
fun sanitizeNoteText(text: String, trim: Boolean = true): String {
    val kept = mutableListOf<String>()
    var images = 0
    noteSegments(text).forEach { segment ->
        when (segment) {
            is NoteSegment.Text -> kept += segment.text
            is NoteSegment.Image -> if (images < NOTE_IMAGE_MAX_COUNT) {
                kept += wrap(segment.dataUrl)
                images++
            }
        }
    }
    val bounded = kept.joinToString("").let { if (it.length > NOTE_MAX_CHARS) it.substring(0, NOTE_MAX_CHARS) else it }
    return if (trim) bounded.trim() else bounded
}

/** Outcome of adding a picked image, with a message safe to show in the UI. */
sealed class ImagePick {
    data class Ok(val dataUrl: String) : ImagePick()
    data class Error(val message: String) : ImagePick()
}

/**
 * Reads an image URI, rejects non-images and oversized sources, downscales it and re-encodes as
 * JPEG. Re-encoding drops EXIF and other metadata (privacy) and bounds what goes into a note.
 */
fun prepareNoteImage(context: Context, uri: Uri): ImagePick {
    return try {
        val stream = context.contentResolver.openInputStream(uri)
            ?: return ImagePick.Error("That image could not be opened.")
        val source = stream.use { readCapped(it, SOURCE_MAX_BYTES) }
            ?: return ImagePick.Error("That file is too large to add (12 MB limit).")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return ImagePick.Error("That file is not an image.")
        }
        if (bounds.outWidth > 8000 || bounds.outHeight > 8000) {
            return ImagePick.Error("That image has very large dimensions.")
        }
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > NOTE_IMAGE_MAX_DIMENSION) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            source, 0, source.size, BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return ImagePick.Error("That image could not be read.")

        // Flatten onto white so transparent PNGs don't turn black, and drop any embedded metadata.
        val flat = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(android.graphics.Color.WHITE)
            drawBitmap(decoded, 0f, 0f, null)
        }
        decoded.recycle()

        val out = ByteArrayOutputStream()
        var quality = 82
        var encoded: ByteArray
        while (true) {
            out.reset()
            flat.compress(Bitmap.CompressFormat.JPEG, quality, out)
            encoded = out.toByteArray()
            if (encoded.size <= NOTE_IMAGE_MAX_BYTES || quality <= 45) break
            quality -= 12
        }
        flat.recycle()
        if (encoded.size > NOTE_IMAGE_MAX_BYTES) {
            return ImagePick.Error("That image is too large even after compression.")
        }
        ImagePick.Ok(DATA_URL + Base64.encodeToString(encoded, Base64.NO_WRAP))
    } catch (t: Throwable) {
        ImagePick.Error("That image could not be added.")
    }
}

/** Decodes a stored note image with a sample size so list rows never hold full-size bitmaps. */
fun decodeNoteImage(dataUrl: String, sampleSize: Int = 2): Bitmap? {
    if (!dataUrl.startsWith(DATA_URL)) return null
    val raw = dataUrl.substring(DATA_URL.length)
    if (raw.length > DATA_URL.length + NOTE_IMAGE_MAX_BYTES * 4 / 3 + 8) return null
    val bytes = try {
        Base64.decode(raw, Base64.NO_WRAP)
    } catch (t: Throwable) {
        return null
    }
    if (bytes.isEmpty() || bytes.size > NOTE_IMAGE_MAX_BYTES) return null
    return try {
        val bitmap = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) },
        ) ?: return null
        if (bitmap.width > NOTE_IMAGE_MAX_DIMENSION * 2 || bitmap.height > NOTE_IMAGE_MAX_DIMENSION * 2) {
            bitmap.recycle()
            null
        } else bitmap
    } catch (t: Throwable) {
        null
    }
}

private fun readCapped(stream: InputStream, limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = stream.read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
