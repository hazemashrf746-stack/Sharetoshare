package com.agon.app.data

import android.content.ContentResolver
import android.content.Context
import android.content.ContentUris
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import com.agon.app.core.baseName
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Reads the system media index page by page. All work happens on IO; the UI only ever
 * observes immutable snapshots emitted by the repository.
 */
class MediaStoreIndexer(private val context: Context) {

    private val cr: ContentResolver get() = context.contentResolver

    companion object {
        const val PAGE_SIZE = 300
    }

    fun contentUri(kind: MediaKind, volume: String): Uri = when (kind) {
        MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(volume)
        MediaKind.AUDIO -> MediaStore.Audio.Media.getContentUri(volume)
        MediaKind.IMAGE -> MediaStore.Images.Media.getContentUri(volume)
    }

    fun volumes(includeInternal: Boolean): List<String> =
        if (includeInternal) listOf("external", "internal") else listOf("external")

    private fun projectionFor(kind: MediaKind): Array<String> {
        val base = mutableListOf(
            "_id", "_display_name", "mime_type", "_size", "date_added", "date_modified",
            "width", "height", "bucket_display_name", "_data",
        )
        when (kind) {
            MediaKind.VIDEO -> base.add("duration")
            MediaKind.AUDIO -> base.addAll(listOf("duration", "title", "artist", "album", "album_id", "track"))
            MediaKind.IMAGE -> Unit
        }
        return base.toTypedArray()
    }

    /** Emits one page at a time so the library appears progressively. */
    fun scan(kind: MediaKind, includeInternal: Boolean, sinceSec: Long = 0L): Flow<List<MediaEntry>> = flow {
        for (volume in volumes(includeInternal)) {
            var offset = 0
            while (true) {
                val page = queryPage(kind, volume, sinceSec, offset)
                if (page.isEmpty()) break
                emit(page)
                if (page.size < PAGE_SIZE) break
                offset += PAGE_SIZE
            }
        }
    }.flowOn(Dispatchers.IO)

    fun queryIds(kind: MediaKind, includeInternal: Boolean): Set<Long> {
        val ids = HashSet<Long>()
        for (volume in volumes(includeInternal)) {
            try {
                cr.query(contentUri(kind, volume), arrayOf("_id"), null, null, null)?.use { c ->
                    val idx = c.getColumnIndex("_id")
                    if (idx >= 0) while (c.moveToNext()) ids.add(c.getLong(idx))
                }
            } catch (_: Throwable) {
            }
        }
        return ids
    }

    private fun queryPage(kind: MediaKind, volume: String, sinceSec: Long, offset: Int): List<MediaEntry> {
        val projection = projectionFor(kind)
        val selection = if (sinceSec > 0L) "date_modified > ?" else null
        val args = if (sinceSec > 0L) arrayOf(sinceSec.toString()) else null
        val uri = contentUri(kind, volume)
        val paged = try {
            readAll(uri, projection, selection, args, "date_added DESC LIMIT $PAGE_SIZE OFFSET $offset", kind, volume)
        } catch (_: Throwable) {
            null
        }
        if (paged != null) return paged
        // Fallback when the provider rejects the LIMIT clause: page in memory.
        return try {
            val all = readAll(uri, projection, selection, args, "date_added DESC", kind, volume)
            all.drop(offset).take(PAGE_SIZE)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun readAll(
        uri: Uri,
        projection: Array<String>,
        selection: String?,
        args: Array<String>?,
        sort: String,
        kind: MediaKind,
        volume: String,
    ): List<MediaEntry> {
        val out = ArrayList<MediaEntry>()
        cr.query(uri, projection, selection, args, sort)?.use { c ->
            while (c.moveToNext()) {
                readEntry(c, kind, volume)?.let { out.add(it) }
            }
        }
        return out
    }

    private fun readEntry(c: Cursor, kind: MediaKind, volume: String): MediaEntry? {
        val idIdx = c.getColumnIndex("_id")
        if (idIdx < 0 || c.isNull(idIdx)) return null
        val id = c.getLong(idIdx)

        fun str(name: String): String? {
            val i = c.getColumnIndex(name)
            return if (i >= 0 && !c.isNull(i)) c.getString(i) else null
        }

        fun long(name: String): Long {
            val i = c.getColumnIndex(name)
            return if (i >= 0 && !c.isNull(i)) c.getLong(i) else 0L
        }

        fun int(name: String): Int {
            val i = c.getColumnIndex(name)
            return if (i >= 0 && !c.isNull(i)) c.getInt(i) else 0
        }

        val displayName = str("_display_name").orEmpty()
        val title = str("title")?.takeIf { it.isNotBlank() } ?: baseName(displayName)
        val contentUri = ContentUris.withAppendedId(contentUri(kind, volume), id)
        return MediaEntry(
            id = id,
            uriString = contentUri.toString(),
            kind = kind,
            title = title,
            displayName = displayName,
            mimeType = str("mime_type"),
            size = long("_size"),
            durationMs = long("duration"),
            width = int("width"),
            height = int("height"),
            dateAddedSec = long("date_added"),
            dateModifiedSec = long("date_modified"),
            bucket = str("bucket_display_name").orEmpty(),
            path = str("_data"),
            artist = str("artist")?.takeIf { it.isNotBlank() && it != "<unknown>" },
            album = str("album")?.takeIf { it.isNotBlank() && it != "<unknown>" },
            albumId = long("album_id"),
            track = int("track"),
        )
    }
}

object MediaUris {
    fun albumArt(albumId: Long): Uri? =
        if (albumId <= 0L) null else ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
}