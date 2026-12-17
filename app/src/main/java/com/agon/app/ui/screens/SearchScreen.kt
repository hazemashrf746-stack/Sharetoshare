package com.agon.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import com.agon.app.core.formatDuration
import com.agon.app.data.MediaUris
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.ui.components.MediaListRow
import com.agon.app.ui.components.SectionHeader
import com.agon.app.viewmodel.LibraryViewModel

@Composable
fun SearchScreen(
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val videos by vm.videos.collectAsState()
    val audio by vm.audio.collectAsState()
    val images by vm.images.collectAsState()
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val q = query.trim().lowercase()
    val all = remember(videos.items, audio.items, images.items) {
        videos.items + audio.items + images.items
    }
    val songResults = remember(all, q) {
        if (q.isEmpty()) emptyList()
        else all.filter {
            it.kind == MediaKind.AUDIO && (
                it.title.lowercase().contains(q) ||
                    it.artist?.lowercase()?.contains(q) == true ||
                    it.album?.lowercase()?.contains(q) == true
                )
        }
    }
    val videoResults = remember(all, q) {
        if (q.isEmpty()) emptyList() else all.filter { it.kind == MediaKind.VIDEO && it.title.lowercase().contains(q) }
    }
    val imageResults = remember(all, q) {
        if (q.isEmpty()) emptyList() else all.filter { it.kind == MediaKind.IMAGE && it.title.lowercase().contains(q) }
    }
    val artists = remember(audio.items, q) {
        if (q.isEmpty()) emptyMap()
        else audio.items.filter { it.artist?.lowercase()?.contains(q) == true }.groupBy { it.artist ?: "غير معروف" }
    }
    val albums = remember(audio.items, q) {
        if (q.isEmpty()) emptyMap()
        else audio.items.filter { it.album?.lowercase()?.contains(q) == true }.groupBy { it.album ?: "غير معروف" }
    }
    val folders = remember(all, q) {
        if (q.isEmpty()) emptyMap()
        else all.filter { it.folderName.lowercase().contains(q) }.groupBy { it.folderName }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "بحث", onBack = onBack)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("ابحث في الأغاني والفنانين والألبومات والمجلدات والفيديو والصور") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focusRequester),
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 96.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (q.isNotEmpty() && songResults.isEmpty() && videoResults.isEmpty() && imageResults.isEmpty() &&
                artists.isEmpty() && albums.isEmpty() && folders.isEmpty()
            ) {
                item {
                    Text(
                        text = "لا توجد نتائج مطابقة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            if (artists.isNotEmpty()) {
                item { SectionHeader("الفنانون") }
                items(artists.entries.toList(), key = { "artist-${it.key}" }) { (artist, list) ->
                    MediaListRow(
                        title = artist,
                        subtitle = "${list.size} أغنية",
                        artworkModel = MediaUris.albumArt(list.firstOrNull()?.albumId ?: 0L),
                        fallbackIcon = Icons.Default.Person,
                        onClick = { onOpenMedia(list, 0) },
                    )
                }
            }
            if (albums.isNotEmpty()) {
                item { SectionHeader("الألبومات") }
                items(albums.entries.toList(), key = { "album-${it.key}" }) { (album, list) ->
                    MediaListRow(
                        title = album,
                        subtitle = list.firstOrNull()?.artist ?: "—",
                        artworkModel = MediaUris.albumArt(list.firstOrNull()?.albumId ?: 0L),
                        fallbackIcon = Icons.Default.Album,
                        onClick = { onOpenMedia(list, 0) },
                    )
                }
            }
            if (folders.isNotEmpty()) {
                item { SectionHeader("المجلدات") }
                items(folders.entries.toList(), key = { "folder-${it.key}" }) { (folder, list) ->
                    MediaListRow(
                        title = folder,
                        subtitle = "${list.size} ملف",
                        artworkModel = null,
                        fallbackIcon = Icons.Default.Folder,
                        onClick = { onOpenMedia(list, 0) },
                    )
                }
            }
            if (songResults.isNotEmpty()) {
                item { SectionHeader("الأغاني") }
                itemsIndexed(songResults, key = { _, item -> "song-${item.id}" }) { index, entry ->
                    MediaListRow(
                        title = entry.title,
                        subtitle = listOfNotNull(entry.artist, entry.album).joinToString(" · "),
                        artworkModel = MediaUris.albumArt(entry.albumId),
                        trailing = formatDuration(entry.durationMs),
                        fallbackIcon = Icons.Default.Album,
                        onClick = { onOpenMedia(songResults, index) },
                    )
                }
            }
            if (videoResults.isNotEmpty()) {
                item { SectionHeader("الفيديو") }
                itemsIndexed(videoResults, key = { _, item -> "video-${item.id}" }) { index, entry ->
                    MediaListRow(
                        title = entry.title,
                        subtitle = entry.folderName,
                        artworkModel = entry.uri,
                        videoFrameMs = 1500L,
                        trailing = formatDuration(entry.durationMs),
                        fallbackIcon = Icons.Default.Album,
                        onClick = { onOpenMedia(videoResults, index) },
                    )
                }
            }
            if (imageResults.isNotEmpty()) {
                item { SectionHeader("الصور") }
                itemsIndexed(imageResults, key = { _, item -> "image-${item.id}" }) { index, entry ->
                    MediaListRow(
                        title = entry.title,
                        subtitle = entry.folderName,
                        artworkModel = entry.uri,
                        fallbackIcon = Icons.Default.Album,
                        onClick = { onOpenMedia(imageResults, index) },
                    )
                }
            }
        }
    }
}