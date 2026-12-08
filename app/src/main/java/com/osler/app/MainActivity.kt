package com.osler.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
        when (intent.action) {
            Intent.ACTION_SEND -> PendingImport.offer(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            )
            Intent.ACTION_SEND_MULTIPLE -> PendingImport.offerAll(
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            )
            Intent.ACTION_VIEW -> PendingImport.offer(intent.data)
        }
    }
}
