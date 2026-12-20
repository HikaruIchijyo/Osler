package com.osler.app.data

/**
 * One-shot query for the Search screen. A selection tooltip's Search action sets this and opens
 * the app's own Search screen, which then runs immediately with the seeded query.
 */
object SearchSeed {
    @Volatile
    var query: String? = null
}
