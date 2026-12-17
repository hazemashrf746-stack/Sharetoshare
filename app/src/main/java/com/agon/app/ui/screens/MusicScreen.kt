package com.agon.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agon.app.core.formatDuration
import com.agon.app.data.MediaUris
import com.agon.app.data.model.MediaEntry
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.ErrorState
import com.agon.app.ui.components.LoadingState
import com.agon.app.ui.components.MediaActionSheet
import com.agon.app.ui.components.MediaArtwork
import com.agon.app.ui.components.MediaListRow
import com.agon.app.viewmodel.LibraryViewModel

private enum class MusicTab(val label: String) {
    SONGS("الأغاني"), ARTISTS("الفنانون"), ALBUMS("الألبومات"), FOLDERS("المجلدات")
}

@Composable
fun MusicScreen(
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onSearch: () -> Unit,
) {
    val state by vm.audio.collectAsState()
    val isTv = LocalIsTv.current
    var tab by remember { mutableIntStateOf(0) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var sheetEntry by remember { mutableStateOf<MediaEntry?>(null) }

    val songs = remember(state.items) { state.items.sortedBy { it.title.lowercase() } }
    val artists = remember(songs) {
        songs.groupBy { it.artist ?: "غير معروف" }.toSortedMap()
    }
    val albums = remember(songs) {
        songs.groupBy { it.album ?: "غير معروف" }.toSortedMap()
    }
    val folders = remember(songs) {
        songs.groupBy { it.folderName.ifBlank { "غير معروف" } }.toSortedMap()
    }

    val drilldown = when {
        selectedArtist != null -> artists[selectedArtist].orEmpty()
        selectedAlbum != null -> albums[selectedAlbum].orEmpty()
        selectedFolder != null -> folders[selectedFolder].orEmpty()
        else -> null
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (drilldown != null) {
                IconButton(onClick = {
                    selectedArtist = null
                    selectedAlbum = null
                    selectedFolder = null
                }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
                }
            }
            Text(
                text = drilldownTitle(selectedArtist, selectedAlbum, selectedFolder) ?: "الموسيقى (${songs.size})",
                style = if (isTv) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onSearch) {
                Icon(Icons.Default.Search, contentDescription = "بحث")
            }
            IconButton(onClick = { vm.rescan() }) {
                Icon(Icons.Default.Refresh, contentDescription = "تحديث")
            }
        }

        if (drilldown == null) {
            TabRow(selectedTabIndex = tab) {
                MusicTab.entries.forEachIndexed { index, item ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(item.label) },
                    )
                }
            }
        }

        if (state.loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        when {
            state.error != null -> ErrorState(state.error!!, onRetry = { vm.rescan() })
            state.loading && songs.isEmpty() -> LoadingState("جارٍ فهرسة الموسيقى…")
            songs.isEmpty() -> EmptyState(
                icon = Icons.Default.MusicNote,
                title = "لا توجد ملفات صوتية",
                message = "لم يتم العثور على موسيقى على هذا الجهاز.",
                actionLabel = "إعادة الفحص",
                onAction = { vm.rescan() },
            )

            drilldown != null -> {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.clickable { onOpenMedia(drilldown, 0) },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("تشغيل الكل")
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.clickable {
                                onOpenMedia(drilldown.shuffled(), 0)
                            },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.Shuffle, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("خلط")
                            }
                        }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 96.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        itemsIndexed(drilldown, key = { _, item -> item.id }) { index, entry ->
                            SongRow(
                                entry = entry,
                                index = index,
                                onClick = { onOpenMedia(drilldown, index) },
                                onMore = { sheetEntry = entry },
                            )
                        }
                    }
                }
            }

            else -> when (MusicTab.entries[tab]) {
                MusicTab.SONGS -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    itemsIndexed(songs, key = { _, item -> item.id }) { index, entry ->
                        SongRow(
                            entry = entry,
                            index = index,
                            onClick = { onOpenMedia(songs, index) },
                            onMore = { sheetEntry = entry },
                        )
                    }
                }

                MusicTab.ARTISTS -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    items(artists.entries.toList(), key = { it.key }) { (artist, list) ->
                        GroupRow(
                            title = artist,
                            subtitle = "${list.size} أغنية",
                            icon = Icons.Default.Person,
                            artwork = MediaUris.albumArt(list.firstOrNull()?.albumId ?: 0L),
                            onClick = { selectedArtist = artist },
                        )
                    }
                }

                MusicTab.ALBUMS -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    items(albums.entries.toList(), key = { it.key }) { (album, list) ->
                        GroupRow(
                            title = album,
                            subtitle = "${list.firstOrNull()?.artist ?: "—"} · ${list.size} أغنية",
                            icon = Icons.Default.Album,
                            artwork = MediaUris.albumArt(list.firstOrNull()?.albumId ?: 0L),
                            onClick = { selectedAlbum = album },
                        )
                    }
                }

                MusicTab.FOLDERS -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    items(folders.entries.toList(), key = { it.key }) { (folder, list) ->
                        GroupRow(
                            title = folder,
                            subtitle = "${list.size} ملف",
                            icon = Icons.Default.Folder,
                            artwork = MediaUris.albumArt(list.firstOrNull()?.albumId ?: 0L),
                            onClick = { selectedFolder = folder },
                        )
                    }
                }
            }
        }
    }

    sheetEntry?.let { entry ->
        MediaActionSheet(
            entry = entry,
            vm = vm,
            onDismiss = { sheetEntry = null },
            onPlay = {
                val list = drilldown ?: songs
                onOpenMedia(list, list.indexOf(entry).coerceAtLeast(0))
            },
        )
    }
}

private fun drilldownTitle(artist: String?, album: String?, folder: String?): String? =
    artist ?: album ?: folder

@Composable
private fun SongRow(
    entry: MediaEntry,
    index: Int,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    MediaListRow(
        title = entry.title,
        subtitle = listOfNotNull(entry.artist, entry.album).joinToString(" · ").ifBlank { entry.folderName },
        artworkModel = MediaUris.albumArt(entry.albumId),
        trailing = formatDuration(entry.durationMs),
        fallbackIcon = Icons.Default.MusicNote,
        onClick = onClick,
        onMore = onMore,
    )
}

@Composable
private fun GroupRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    artwork: Any?,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                MediaArtwork(
                    model = artwork,
                    modifier = Modifier.fillMaxSize(),
                    fallbackIcon = icon,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}