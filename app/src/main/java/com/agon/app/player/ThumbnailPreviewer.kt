package com.agon.app.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scrub preview frames taken straight from the local file with MediaMetadataRetriever.
 * Returns null whenever a frame cannot be produced (remote streams, unsupported codecs),
 * so the UI can fall back to a time-only preview instead of showing anything fake.
 */
class ThumbnailPreviewer(private val context: Context) {

    private val cache = LruCache<String, Bitmap>(32)
    private var retriever: MediaMetadataRetriever? = null
    private var retrieverUri: String? = null

    suspend fun frame(uri: Uri, positionMs: Long): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$uri@$positionMs"
        cache.get(key)?.let { return@withContext it }
        val r = ensureRetriever(uri) ?: return@withContext null
        val us = positionMs * 1000L
        val bitmap = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 384, 216)
            } else {
                r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Throwable) {
            null
        }
        if (bitmap != null) cache.put(key, bitmap)
        bitmap
    }

    private fun ensureRetriever(uri: Uri): MediaMetadataRetriever? {
        val key = uri.toString()
        val current = retriever
        if (current != null && retrieverUri == key) return current
        release()
        return try {
            val r = MediaMetadataRetriever()
            r.setDataSource(context, uri)
            retriever = r
            retrieverUri = key
            r
        } catch (_: Throwable) {
            null
        }
    }

    fun release() {
        runCatching { retriever?.release() }
        retriever = null
        retrieverUri = null
    }
}