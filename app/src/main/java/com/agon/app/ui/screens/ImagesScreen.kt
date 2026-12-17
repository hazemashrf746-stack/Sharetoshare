package com.agon.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.agon.app.data.model.MediaEntry
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.LocalWindowWidthClass
import com.agon.app.ui.WindowWidthClass
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.ErrorState
import com.agon.app.ui.components.LoadingState
import com.agon.app.ui.components.MediaActionSheet
import com.agon.app.ui.components.MediaArtwork
import com.agon.app.viewmodel.LibraryViewModel

@Composable
fun ImagesScreen(
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onSearch: () -> Unit,
) {
    val state by vm.images.collectAsState()
    val settings by vm.settings.collectAsState()
    val isTv = LocalIsTv.current
    val widthClass = LocalWindowWidthClass.current
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var sheetEntry by remember { mutableStateOf<MediaEntry?>(null) }

    val folders = remember(state.items) {
        state.items.map { it.folderName }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = remember(state.items, selectedFolder) {
        val base = if (selectedFolder == null) state.items else state.items.filter { it.folderName == selectedFolder }
        base.sortedByDescending { it.dateAddedSec }
    }
    val columns = when {
        isTv -> 4
        widthClass == WindowWidthClass.EXPANDED -> (settings.imageGridColumns + 2)
        widthClass == WindowWidthClass.MEDIUM -> (settings.imageGridColumns + 1)
        else -> settings.imageGridColumns
    }.coerceIn(2, 8)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "الصور (${filtered.size})",
                style = if (isTv) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onSearch) {
                Icon(Icons.Default.Search, contentDescription = "بحث")
            }
            IconButton(onClick = {
                val next = if (settings.imageGridColumns >= 5) 2 else settings.imageGridColumns + 1
                vm.updateSettings { it.copy(imageGridColumns = next) }
            }) {
                Icon(Icons.Default.Image, contentDescription = "حجم الشبكة")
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
            state.loading && filtered.isEmpty() -> LoadingState("جارٍ فهرسة الصور…")
            filtered.isEmpty() -> EmptyState(
                icon = Icons.Default.Image,
                title = "لا توجد صور",
                message = "لم يتم العثور على صور على هذا الجهاز.",
                actionLabel = "إعادة الفحص",
                onAction = { vm.rescan() },
            )

            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(filtered, key = { it.id }) { entry ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenMedia(filtered, filtered.indexOf(entry)) },
                    ) {
                        MediaArtwork(
                            model = entry.uri,
                            modifier = Modifier.fillMaxSize(),
                            fallbackIcon = Icons.Default.Image,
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
            onPlay = { onOpenMedia(filtered, filtered.indexOf(entry).coerceAtLeast(0)) },
        )
    }
}