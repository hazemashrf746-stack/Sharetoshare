package com.agon.app.ui

import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind

/** Carries "play this list from this index" across navigation without serialising lists. */
object PlaybackLauncher {

    data class Request(
        val entries: List<MediaEntry>,
        val index: Int,
        val kind: MediaKind,
        val startMs: Long = 0L,
    )

    @Volatile
    private var pending: Request? = null

    fun request(entries: List<MediaEntry>, index: Int = 0, startMs: Long = 0L) {
        if (entries.isEmpty()) return
        val safe = index.coerceIn(0, entries.lastIndex)
        pending = Request(entries, safe, entries[safe].kind, startMs)
    }

    /** Returns the current request and keeps it so configuration changes can re-read it. */
    fun take(): Request? = pending

    fun peek(): Request? = pending

    fun clear() {
        pending = null
    }
}