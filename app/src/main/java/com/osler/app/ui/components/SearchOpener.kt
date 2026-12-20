package com.osler.app.ui.components

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Opens the app's Search screen, seeded with [query]. Provided by OslerApp; the selection
 * tooltip's Search action uses it instead of launching an external web search.
 */
val LocalSearchOpener = staticCompositionLocalOf<((String) -> Unit)?> { null }
