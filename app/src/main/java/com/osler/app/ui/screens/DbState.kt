package com.osler.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One-shot background read whose result refreshes whenever [keys] change. */
@Composable
internal fun <T> rememberDbState(
    vararg keys: Any?,
    read: suspend () -> T?,
): T? {
    var result by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(*keys) {
        result = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() }
    }
    return result
}
