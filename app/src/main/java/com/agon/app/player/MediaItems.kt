package com.agon.app.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.agon.app.data.MediaUris
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind

fun MediaEntry.toMediaItem(
    subtitleConfigurations: List<MediaItem.SubtitleConfiguration> = emptyList(),
): MediaItem {
    val builder = MediaItem.Builder()
        .setMediaId(uriString)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setSubtitleConfigurations(subtitleConfigurations)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(MediaUris.albumArt(albumId))
                .setIsPlayable(true)
                .setMediaType(
                    when (kind) {
                        MediaKind.VIDEO -> MediaMetadata.MEDIA_TYPE_VIDEO
                        MediaKind.AUDIO -> MediaMetadata.MEDIA_TYPE_MUSIC
                        MediaKind.IMAGE -> MediaMetadata.MEDIA_TYPE_MIXED
                    },
                )
                .build(),
        )
    mimeType?.let { builder.setMimeType(it) }
    return builder.build()
}

fun MediaItem.subtitleConfigurations(): List<MediaItem.SubtitleConfiguration> =
    localConfiguration?.subtitleConfigurations ?: emptyList()

fun MediaItem.artworkUri(): Uri? = mediaMetadata.artworkUri

fun MediaItem.kind(): MediaKind = when (mediaMetadata.mediaType) {
    MediaMetadata.MEDIA_TYPE_VIDEO, MediaMetadata.MEDIA_TYPE_MOVIE, MediaMetadata.MEDIA_TYPE_TV_SHOW ->
        MediaKind.VIDEO
    else -> MediaKind.AUDIO
}