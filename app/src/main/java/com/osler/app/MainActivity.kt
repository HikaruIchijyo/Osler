package com.osler.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat

/**
 * A file handed to Osler from another app (Telegram, a file manager, a browser download).
 * The activity parks the URI here; the app navigates to Import and consumes it.
 */
object PendingImport {
    var uris: List<Uri> by mutableStateOf(emptyList())
        private set

    fun offer(uri: Uri?) { if (uri != null) this.uris = listOf(uri) }

    fun offerAll(list: List<Uri>) { if (list.isNotEmpty()) this.uris = list }

    fun take(): List<Uri> = uris.also { uris = emptyList() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readIntent(intent)
        setContent { OslerApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        // ACTION_MAIN is the normal launcher path; never treat it as an import.
        if (action == Intent.ACTION_MAIN) return
        when (action) {
            Intent.ACTION_SEND -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: intent.data
                offerIfPack(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                    .ifEmpty { intent.clipData?.let { cd -> (0 until cd.itemCount).mapNotNull { i -> cd.getItemAt(i).uri } } ?: emptyList() }
                PendingImport.offerAll(list.filter(::looksLikePackUri))
            }
            Intent.ACTION_VIEW, Intent.ACTION_OPEN_DOCUMENT -> {
                val clip = intent.clipData?.let { cd -> (0 until cd.itemCount).mapNotNull { i -> cd.getItemAt(i).uri } } ?: emptyList()
                val all = buildList {
                    intent.data?.let { add(it) }
                    addAll(clip)
                    if (isEmpty()) {
                        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { add(it) }
                    }
                }.distinct().filter(::looksLikePackUri)
                when {
                    all.size > 1 -> PendingImport.offerAll(all)
                    else -> PendingImport.offer(all.firstOrNull())
                }
            }
            else -> Unit
        }
    }

    private fun offerIfPack(uri: Uri?) {
        if (uri != null && looksLikePackUri(uri)) PendingImport.offer(uri)
    }

    private fun looksLikePackUri(uri: Uri): Boolean {
        // Only local content/file URIs can be pack imports. Reject custom/remote schemes
        // regardless of the claimed name or MIME type.
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") return false
        val name = displayName(uri) ?: uri.lastPathSegment.orEmpty()
        val lower = name.lowercase()
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull()?.lowercase().orEmpty()
        val hasPackExt = lower.endsWith(".zip") || lower.endsWith(".osler") || lower.endsWith(".oslerpack")
        val hasZipMime = mime == "application/zip" || mime == "application/x-zip-compressed"
        val obviousNonPack = lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
            lower.endsWith(".gif") || lower.endsWith(".webp") || lower.endsWith(".pdf") ||
            lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".mp4") ||
            lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".apk") ||
            lower.endsWith(".html") || lower.endsWith(".htm")
        if (hasPackExt || hasZipMime) return true
        if (obviousNonPack) return false
        // Unknown name/mime (e.g. content URI with octet-stream): allow VIEW/OPEN_DOCUMENT/SEND
        // to keep real pack imports working, but do not invent imports from ACTION_MAIN/else.
        return mime.isBlank() || mime == "application/octet-stream" || mime == "*/*"
    }

    private fun displayName(uri: Uri): String? =
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
}
