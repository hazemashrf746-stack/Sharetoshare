package com.agon.app.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.agon.app.core.ContainerSupport
import com.agon.app.core.formatDuration
import com.agon.app.core.formatFileSize
import com.agon.app.data.model.MediaEntry
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.LocalWindowWidthClass
import com.agon.app.ui.WindowWidthClass
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.ErrorState
import com.agon.app.ui.components.LoadingState
import com.agon.app.ui.components.MediaActionSheet
import com.agon.app.ui.components.MediaGridCard
import com.agon.app.ui.components.MediaListRow
import com.agon.app.viewmodel.LibraryViewModel

private enum class VideoSort(val label: String) {
    DATE("الأحدث"), NAME("الاسم"), SIZE("الحجم"), DURATION("المدة")
}

@Composable
fun VideosScreen(
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onSearch: () -> Unit,
) {
    val state by vm.videos.collectAsState()
    val positions by vm.positions.collectAsState()
    val settings by vm.settings.collectAsState()
    val isTv = LocalIsTv.current
    val widthClass = LocalWindowWidthClass.current

    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(VideoSort.DATE) }
    var sortMenu by remember { mutableStateOf(false) }
    var sheetEntry by remember { mutableStateOf<MediaEntry?>(null) }

    val folders = remember(state.items) {
        state.items.map { it.folderName }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = remember(state.items, selectedFolder, sort) {
        val base = if (selectedFolder == null) state.items else state.items.filter { it.folderName == selectedFolder }
        when (sort) {
            VideoSort.DATE -> base.sortedByDescending { it.dateAddedSec }
            VideoSort.NAME -> base.sortedBy { it.title.lowercase() }
            VideoSort.SIZE -> base.sortedByDescending { it.size }
            VideoSort.DURATION -> base.sortedByDescending { it.durationMs }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "الفيديو (${filtered.size})",
                style = if (isTv) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onSearch) {
                Icon(Icons.Default.Search, contentDescription = "بحث")
            }
            IconButton(onClick = { vm.updateSettings { it.copy(videoGrid = !it.videoGrid) } }) {
                Icon(
                    imageVector = if (settings.videoGrid) Icons.Default.ViewList else Icons.Default.GridView,
                    contentDescription = "تبديل العرض",
                )
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.Default.Sort, contentDescription = "ترتيب")
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    VideoSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                sort = option
                                sortMenu = false
                            },
                        )
                    }
                }
            }
            IconButton(onClick = { vm.rescan() }) {
                Icon(Icons.Default.Refresh, contentDescription = "تحديث")
            }
        }

        if (folders.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                item {
                    FilterChip(
                        selected = selectedFolder == null,
                        onClick = { selectedFolder = null },
                        label = { Text("الكل") },
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
                items(folders, key = { it }) { folder ->
                    FilterChip(
                        selected = selectedFolder == folder,
                        onClick = { selectedFolder = if (selectedFolder == folder) null else folder },
                        label = { Text(folder) },
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
            }
        }

        if (state.loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        when {
            state.error != null -> ErrorState(state.error!!, onRetry = { vm.rescan() })
            state.loading && filtered.isEmpty() -> LoadingState("جارٍ فهرسة الفيديو…")
            filtered.isEmpty() -> EmptyState(
                icon = Icons.Default.Movie,
                title = "لا توجد ملفات فيديو",
                message = "لم يتم العثور على فيديو على هذا الجهاز.",
                actionLabel = "إعادة الفحص",
                onAction = { vm.rescan() },
            )

            else -> {
                if (settings.videoGrid || widthClass != WindowWidthClass.COMPACT) {
                    val columns = when {
                        isTv -> 3
                        widthClass == WindowWidthClass.EXPANDED -> 4
                        widthClass == WindowWidthClass.MEDIUM -> 3
                        else -> 2
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        items(filtered, key = { it.id }) { entry ->
                            val saved = positions[entry.uriString]
                            MediaGridCard(
                                title = entry.title,
                                subtitle = entry.folderName,
                                artworkModel = entry.uri,
                                videoFrameMs = saved?.positionMs?.takeIf { it > 0 } ?: 1500L,
                                badge = formatDuration(entry.durationMs),
                                progress = if (saved != null && saved.durationMs > 0) {
                                    saved.positionMs.toFloat() / saved.durationMs
                                } else {
                                    null
                                },
                                fallbackIcon = Icons.Default.Movie,
                                onClick = { onOpenMedia(filtered, filtered.indexOf(entry)) },
                                onMore = { sheetEntry = entry },
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 96.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        itemsIndexed(filtered, key = { _, item -> item.id }) { index, entry ->
                            val saved = positions[entry.uriString]
                            MediaListRow(
                                title = entry.title,
                                subtitle = listOfNotNull(
                                    entry.folderName.takeIf { it.isNotBlank() },
                                    formatFileSize(vm.appContext, entry.size),
                                ).joinToString(" · "),
                                artworkModel = entry.uri,
                                videoFrameMs = saved?.positionMs?.takeIf { it > 0 } ?: 1500L,
                                trailing = formatDuration(entry.durationMs),
                                fallbackIcon = Icons.Default.Movie,
                                onClick = { onOpenMedia(filtered, index) },
                                onMore = { sheetEntry = entry },
                            )
                            if (ContainerSupport.isKnownUnsupported(entry.mimeType, entry.displayName)) {
                                Row(
                                    Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "صيغة قد لا تعمل على هذا الجهاز",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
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
            onPlay = { onOpenMedia(filtered, filtered.indexOf(entry).coerceAtLeast(0)) },
        )
    }
}