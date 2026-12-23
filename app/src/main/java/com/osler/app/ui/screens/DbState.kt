package com.osler.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One-shot background read whose result refreshes whenever [keys] change. */
@Composable
internal fun <T> rememberDbState(
    vararg keys: Any?,
    read: suspend () -> T?,
): T? {
    val result: MutableState<T?> = remember { mutableStateOf<T?>(null) }
    LaunchedEffect(*keys) {
        result.value = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() }
    }
    return result.value
}
