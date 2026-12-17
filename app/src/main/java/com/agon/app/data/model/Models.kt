package com.agon.app.data.model

import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class MediaKind { VIDEO, AUDIO, IMAGE }

enum class MediaSource { LOCAL, REMOTE }

@Immutable
data class MediaEntry(
    val id: Long,
    val uriString: String,
    val kind: MediaKind,
    val title: String,
    val displayName: String,
    val mimeType: String?,
    val size: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val bucket: String,
    val path: String?,
    val artist: String? = null,
    val album: String? = null,
    val albumId: Long = 0L,
    val track: Int = 0,
    val source: MediaSource = MediaSource.LOCAL,
    val remoteSessionId: String? = null,
    val remotePath: String? = null,
) {
    val uri: Uri get() = Uri.parse(uriString)

    val folderName: String
        get() = when {
            bucket.isNotBlank() -> bucket
            path != null -> path.substringBeforeLast('/', "").substringAfterLast('/', "")
            else -> ""
        }

    fun toStored(): StoredItem = StoredItem(
        uri = uriString,
        kind = kind.name,
        title = title,
        displayName = displayName,
        mimeType = mimeType,
        size = size,
        durationMs = durationMs,
        width = width,
        height = height,
        artist = artist,
        album = album,
        albumId = albumId,
        source = source.name,
        remoteSessionId = remoteSessionId,
        remotePath = remotePath,
    )
}

@Serializable
data class StoredItem(
    val uri: String,
    val kind: String,
    val title: String,
    val displayName: String = title,
    val mimeType: String? = null,
    val size: Long = 0L,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val artist: String? = null,
    val album: String? = null,
    val albumId: Long = 0L,
    val source: String = MediaSource.LOCAL.name,
    val remoteSessionId: String? = null,
    val remotePath: String? = null,
) {
    fun toEntry(id: Long = uri.hashCode().toLong()): MediaEntry = MediaEntry(
        id = id,
        uriString = uri,
        kind = runCatching { MediaKind.valueOf(kind) }.getOrDefault(MediaKind.AUDIO),
        title = title,
        displayName = displayName,
        mimeType = mimeType,
        size = size,
        durationMs = durationMs,
        width = width,
        height = height,
        dateAddedSec = 0L,
        dateModifiedSec = 0L,
        bucket = "",
        path = null,
        artist = artist,
        album = album,
        albumId = albumId,
        source = runCatching { MediaSource.valueOf(source) }.getOrDefault(MediaSource.LOCAL),
        remoteSessionId = remoteSessionId,
        remotePath = remotePath,
    )
}

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val items: List<StoredItem> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class RecentEntry(
    val uri: String,
    val kind: String,
    val title: String,
    val artist: String? = null,
    val albumId: Long = 0L,
    val lastPlayedMs: Long,
    val positionMs: Long = 0L,
)

@Serializable
data class PlaybackPosition(
    val uri: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
)

@Serializable
data class StoredQueue(
    val items: List<StoredItem> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
)

@Serializable
data class AppSettings(
    val seekStepSec: Int = 10,
    /** ask | resume | restart */
    val resumeMode: String = "ask",
    val subtitleEnabled: Boolean = true,
    val subtitleSizeScale: Float = 1f,
    val subtitleBottomFraction: Float = 0.08f,
    val subtitleBackground: Boolean = true,
    val gesturesEnabled: Boolean = true,
    val doubleTapSeek: Boolean = true,
    val autoPip: Boolean = true,
    /** system | light | dark */
    val themeMode: String = "system",
    val rememberBrightness: Boolean = false,
    val lastBrightness: Float = -1f,
    val incognito: Boolean = false,
    val includeInternal: Boolean = false,
    val imageGridColumns: Int = 3,
    val videoGrid: Boolean = false,
    val pauseOnHeadsetUnplug: Boolean = true,
)