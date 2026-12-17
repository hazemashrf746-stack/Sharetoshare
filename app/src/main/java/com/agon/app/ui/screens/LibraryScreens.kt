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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.agon.app.core.formatRelativeTime
import com.agon.app.data.MediaUris
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.MediaActionSheet
import com.agon.app.ui.components.MediaArtwork
import com.agon.app.ui.components.MediaGridCard
import com.agon.app.ui.components.MediaListRow
import com.agon.app.viewmodel.LibraryViewModel

@Composable
fun FavoritesScreen(
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val favorites by vm.favorites.collectAsState()
    val videos by vm.videos.collectAsState()
    val audio by vm.audio.collectAsState()
    val images by vm.images.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var sheetEntry by remember { mutableStateOf<MediaEntry?>(null) }

    val byUri = remember(videos.items, audio.items, images.items) {
        (videos.items + audio.items + images.items).associateBy { it.uriString }
    }
    val entries = remember(favorites, byUri) { favorites.mapNotNull { byUri[it] } }
    val filtered = remember(entries, tab) {
        when (tab) {
            0 -> entries.filter { it.kind == MediaKind.VIDEO }
            1 -> entries.filter { it.kind == MediaKind.AUDIO }
            else -> entries.filter { it.kind == MediaKind.IMAGE }
        }.sortedBy { it.title.lowercase() }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "المفضلة", onBack = onBack)
        TabRow(selectedTabIndex = tab) {
            listOf("فيديو", "موسيقى", "صور").forEachIndexed { index, label ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
            }
        }
        if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Favorite,
                title = "لا توجد عناصر في المفضلة",
                message = "أضف الملفات إلى المفضلة من قائمة الخيارات.",
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                itemsIndexed(filtered, key = { _, item -> item.id }) { index, entry ->
                    MediaListRow(
                        title = entry.title,
                        subtitle = entry.artist ?: entry.folderName,
                        artworkModel = if (entry.kind == MediaKind.AUDIO) MediaUris.albumArt(entry.albumId) else entry.uri,
                        videoFrameMs = if (entry.kind == MediaKind.VIDEO) 1500L else null,
                        trailing = if (entry.durationMs > 0) formatDuration(entry.durationMs) else null,
                        fallbackIcon = iconFor(entry.kind),
                        onClick = { onOpenMedia(filtered, index) },
                        onMore = { sheetEntry = entry },
                    )
                }
            }
        }
    }

    sheetEntry?.let { entry ->
        MediaActionSheet(
            entry = entry,
            vm = vm,
            onDismiss = { sheetEntry = null },
            onPlay = { onOpenMedia(filtered, filtered.indexOf(entry).coerceAtLeast(0)) },
        )
    }
}

@Composable
fun RecentScreen(
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val recents by vm.recents.collectAsState()
    val videos by vm.videos.collectAsState()
    val audio by vm.audio.collectAsState()
    val images by vm.images.collectAsState()
    var tab by remember { mutableIntStateOf(0) }

    val all = remember(videos.items, audio.items, images.items) {
        videos.items + audio.items + images.items
    }
    val byUri = remember(all) { all.associateBy { it.uriString } }
    val played = remember(recents, byUri) { recents.mapNotNull { byUri[it.uri] } }
    val added = remember(all) { all.sortedByDescending { it.dateAddedSec }.take(200) }
    val list = if (tab == 0) played else added

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "السجل",
            onBack = onBack,
            action = {
                if (tab == 0 && played.isNotEmpty()) {
                    TextButton(onClick = { vm.clearHistory() }) { Text("مسح السجل") }
                }
            },
        )
        TabRow(selectedTabIndex = tab) {
            listOf("شُغّل حديثًا", "أُضيف حديثًا").forEachIndexed { index, label ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
            }
        }
        if (list.isEmpty()) {
            EmptyState(
                icon = if (tab == 0) Icons.Default.History else Icons.Default.NewReleases,
                title = if (tab == 0) "لا يوجد سجل تشغيل" else "لا توجد إضافات",
                message = if (tab == 0) "سيظهر هنا ما تشغله." else "لم تتم فهرسة أي ملف بعد.",
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                itemsIndexed(list, key = { _, item -> item.uriString }) { index, entry ->
                    MediaListRow(
                        title = entry.title,
                        subtitle = if (tab == 0) {
                            entry.artist ?: entry.folderName
                        } else {
                            formatRelativeTime(entry.dateAddedSec)
                        },
                        artworkModel = if (entry.kind == MediaKind.AUDIO) MediaUris.albumArt(entry.albumId) else entry.uri,
                        videoFrameMs = if (entry.kind == MediaKind.VIDEO) 1500L else null,
                        trailing = if (entry.durationMs > 0) formatDuration(entry.durationMs) else null,
                        fallbackIcon = iconFor(entry.kind),
                        onClick = { onOpenMedia(list, index) },
                        onMore = null,
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistsScreen(
    vm: LibraryViewModel,
    onOpenPlaylist: (String) -> Unit,
    onBack: () -> Unit,
) {
    val playlists by vm.playlists.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "قوائم التشغيل",
            onBack = onBack,
            action = {
                IconButton(onClick = { showCreate = true }) {
                    Icon(Icons.Default.Add, contentDescription = "قائمة جديدة")
                }
            },
        )
        if (playlists.isEmpty()) {
            EmptyState(
                icon = Icons.Default.PlaylistPlay,
                title = "لا توجد قوائم تشغيل",
                message = "أنشئ قائمة جديدة ثم أضف إليها الملفات من قائمة الخيارات.",
                actionLabel = "إنشاء قائمة",
                onAction = { showCreate = true },
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        Row(
                            Modifier
                                .clickable { onOpenPlaylist(playlist.id) }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                val first = playlist.items.firstOrNull()
                                if (first != null) {
                                    MediaArtwork(
                                        model = if (first.kind == MediaKind.AUDIO.name) {
                                            MediaUris.albumArt(first.albumId)
                                        } else {
                                            android.net.Uri.parse(first.uri)
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                        fallbackIcon = Icons.Default.PlaylistPlay,
                                    )
                                } else {
                                    Icon(Icons.Default.PlaylistPlay, contentDescription = null)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${playlist.items.size} عنصر",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("قائمة تشغيل جديدة") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("الاسم") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        vm.createPlaylist(name)
                        name = ""
                        showCreate = false
                    }
                }) { Text("إنشاء") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val playlists by vm.playlists.collectAsState()
    val playlist = playlists.firstOrNull { it.id == playlistId }
    var showRename by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(playlist?.name.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (playlist == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title = "قائمة التشغيل", onBack = onBack)
            EmptyState(
                icon = Icons.Default.PlaylistPlay,
                title = "القائمة غير موجودة",
                message = "ربما تم حذفها.",
            )
        }
        return
    }

    val entries = remember(playlist) { playlist.items.map { it.toEntry() } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = playlist.name,
            onBack = onBack,
            action = {
                IconButton(onClick = { showRename = true }) {
                    Icon(Icons.Default.Edit, contentDescription = "إعادة تسمية")
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "حذف القائمة")
                }
            },
        )
        if (entries.isEmpty()) {
            EmptyState(
                icon = Icons.Default.PlaylistPlay,
                title = "القائمة فارغة",
                message = "أضف ملفات من قائمة الخيارات لأي ملف.",
            )
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = { onOpenMedia(entries, 0) }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("تشغيل الكل")
                }
                Button(onClick = { onOpenMedia(entries.shuffled(), 0) }) {
                    Icon(Icons.Default.Shuffle, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("خلط")
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                itemsIndexed(entries, key = { index, item -> "${item.uriString}#$index" }) { index, entry ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            MediaListRow(
                                title = entry.title,
                                subtitle = entry.artist ?: entry.displayName,
                                artworkModel = if (entry.kind == MediaKind.AUDIO) {
                                    MediaUris.albumArt(entry.albumId)
                                } else {
                                    entry.uri
                                },
                                videoFrameMs = if (entry.kind == MediaKind.VIDEO) 1500L else null,
                                trailing = if (entry.durationMs > 0) formatDuration(entry.durationMs) else null,
                                fallbackIcon = iconFor(entry.kind),
                                onClick = { onOpenMedia(entries, index) },
                            )
                        }
                        IconButton(
                            onClick = { if (index > 0) vm.reorderPlaylist(playlist.id, index, index - 1) },
                            enabled = index > 0,
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "لأعلى", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                if (index < entries.lastIndex) vm.reorderPlaylist(playlist.id, index, index + 1)
                            },
                            enabled = index < entries.lastIndex,
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "لأسفل", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { vm.removeFromPlaylist(playlist.id, entry.uriString) }) {
                            Icon(Icons.Default.Close, contentDescription = "إزالة", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("إعادة تسمية") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("الاسم") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) vm.renamePlaylist(playlist.id, newName)
                    showRename = false
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("إلغاء") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف قائمة التشغيل؟") },
            text = { Text("سيتم حذف «${playlist.name}» فقط — الملفات نفسها لن تُحذف.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deletePlaylist(playlist.id)
                    onBack()
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    val isTv = LocalIsTv.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
        }
        Text(
            text = title,
            style = if (isTv) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        action?.invoke()
    }
}