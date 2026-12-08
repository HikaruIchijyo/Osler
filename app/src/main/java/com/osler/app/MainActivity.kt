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
    var uri: Uri? by mutableStateOf(null)
        private set

    fun offer(uri: Uri?) { if (uri != null) this.uri = uri }

    fun take(): Uri? = uri.also { uri = null }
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
            Intent.ACTION_VIEW -> PendingImport.offer(intent.data)
        }
    }
}
