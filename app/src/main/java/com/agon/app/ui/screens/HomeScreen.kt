package com.agon.app.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agon.app.R
import com.agon.app.core.formatDuration
import com.agon.app.core.formatRelativeTime
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.MediaArtwork
import com.agon.app.ui.components.MediaGridCard
import com.agon.app.ui.components.SectionHeader
import com.agon.app.ui.components.StatCard
import com.agon.app.viewmodel.LibraryViewModel

@Composable
fun HomeScreen(
    vm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onNavigate: (String) -> Unit,
    onRequestPermissions: () -> Unit,
) {
    val isTv = LocalIsTv.current
    val videos by vm.videos.collectAsState()
    val audio by vm.audio.collectAsState()
    val images by vm.images.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val recents by vm.recents.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val positions by vm.positions.collectAsState()
    val granted by vm.permissionsGranted.collectAsState()

    val allEntries = remember(videos.items, audio.items, images.items) {
        videos.items + audio.items + images.items
    }
    val byUri = remember(allEntries) { allEntries.associateBy { it.uriString } }
    val recentlyAdded = remember(allEntries) {
        allEntries.sortedByDescending { it.dateAddedSec }.take(14)
    }
    val continueWatching = remember(positions, byUri) {
        positions.values
            .sortedByDescending { it.updatedAtMs }
            .mapNotNull { byUri[it.uri] }
            .filter { it.kind == MediaKind.VIDEO }
            .take(10)
    }
    val recentlyPlayed = remember(recents, byUri) {
        recents.mapNotNull { byUri[it.uri] }.take(10)
    }
    val favoriteEntries = remember(favorites, byUri) {
        favorites.mapNotNull { byUri[it] }.take(12)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(if (isTv) 56.dp else 44.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Share to Share",
                        style = if (isTv) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "مركز الوسائط والملفات",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onNavigate("search") }) {
                    Icon(Icons.Default.Search, contentDescription = "بحث")
                }
            }
        }

        if (!granted) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(
                            "يلزم إذن الوصول إلى الوسائط",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "يقرأ التطبيق ملفات الفيديو والصوت والصور الموجودة على جهازك فقط لعرضها وتشغيلها. لا يتم رفع أي ملف إلى أي مكان.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRequestPermissions) { Text("منح الإذن") }
                    }
                }
            }
        } else {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatCard(
                        label = "فيديو",
                        value = videos.items.size.toString(),
                        icon = Icons.Default.Movie,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate("videos") },
                    )
                    StatCard(
                        label = "موسيقى",
                        value = audio.items.size.toString(),
                        icon = Icons.Default.MusicNote,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate("music") },
                    )
                    StatCard(
                        label = "صور",
                        value = images.items.size.toString(),
                        icon = Icons.Default.Image,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate("images") },
                    )
                }
            }

            if (videos.loading || audio.loading || images.loading) {
                item {
                    Text(
                        text = "جارٍ الفهرسة… ${videos.scanned + audio.scanned + images.scanned} عنصر",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (continueWatching.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "متابعة المشاهدة",
                        actionLabel = "كل الفيديو",
                        onAction = { onNavigate("videos") },
                    )
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                        items(continueWatching, key = { it.uriString }) { entry ->
                            val saved = positions[entry.uriString]
                            MediaGridCard(
                                title = entry.title,
                                subtitle = formatDuration(saved?.positionMs ?: 0L),
                                artworkModel = entry.uri,
                                videoFrameMs = saved?.positionMs ?: 1500L,
                                badge = formatDuration(entry.durationMs),
                                progress = if (saved != null && saved.durationMs > 0) {
                                    saved.positionMs.toFloat() / saved.durationMs
                                } else {
                                    null
                                },
                                fallbackIcon = Icons.Default.Movie,
                                modifier = Modifier.width(240.dp),
                                onClick = { onOpenMedia(continueWatching, continueWatching.indexOf(entry)) },
                            )
                        }
                    }
                }
            }

            if (recentlyAdded.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "أُضيف حديثًا",
                        actionLabel = "السجل",
                        onAction = { onNavigate("recent") },
                    )
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                        itemsIndexed(recentlyAdded, key = { _, item -> item.uriString }) { index, entry ->
                            MediaGridCard(
                                title = entry.title,
                                subtitle = formatRelativeTime(entry.dateAddedSec),
                                artworkModel = entry.uri,
                                videoFrameMs = if (entry.kind == MediaKind.VIDEO) 1500L else null,
                                badge = if (entry.durationMs > 0) formatDuration(entry.durationMs) else null,
                                fallbackIcon = iconFor(entry.kind),
                                modifier = Modifier.width(220.dp),
                                onClick = { onOpenMedia(recentlyAdded, index) },
                            )
                        }
                    }
                }
            }

            if (recentlyPlayed.isNotEmpty()) {
                item {
                    SectionHeader(title = "شُغّل حديثًا", actionLabel = "السجل", onAction = { onNavigate("recent") })
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                        items(recentlyPlayed, key = { it.uriString }) { entry ->
                            val list = recentlyPlayed
                            MediaGridCard(
                                title = entry.title,
                                subtitle = entry.artist ?: entry.folderName,
                                artworkModel = entry.uri,
                                videoFrameMs = if (entry.kind == MediaKind.VIDEO) 1500L else null,
                                badge = if (entry.durationMs > 0) formatDuration(entry.durationMs) else null,
                                fallbackIcon = iconFor(entry.kind),
                                modifier = Modifier.width(220.dp),
                                onClick = { onOpenMedia(list, list.indexOf(entry)) },
                            )
                        }
                    }
                }
            }

            if (favoriteEntries.isNotEmpty()) {
                item {
                    SectionHeader(title = "المفضلة", actionLabel = "عرض الكل", onAction = { onNavigate("favorites") })
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                        items(favoriteEntries, key = { it.uriString }) { entry ->
                            val list = favoriteEntries
                            MediaGridCard(
                                title = entry.title,
                                subtitle = entry.artist ?: entry.folderName,
                                artworkModel = entry.uri,
                                videoFrameMs = if (entry.kind == MediaKind.VIDEO) 1500L else null,
                                badge = if (entry.durationMs > 0) formatDuration(entry.durationMs) else null,
                                fallbackIcon = iconFor(entry.kind),
                                modifier = Modifier.width(220.dp),
                                onClick = { onOpenMedia(list, list.indexOf(entry)) },
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "قوائم التشغيل",
                    actionLabel = "إدارة",
                    onAction = { onNavigate("playlists") },
                )
            }
            item {
                if (playlists.isEmpty()) {
                    Text(
                        text = "لا توجد قوائم تشغيل — أنشئ واحدة من قائمة الانتظار أو من خيارات أي ملف",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                } else {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .width(180.dp)
                                    .padding(6.dp),
                            ) {
                                Column(
                                    Modifier
                                        .padding(14.dp),
                                ) {
                                    Icon(
                                        Icons.Default.PlaylistPlay,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "${playlist.items.size} عنصر",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (allEntries.isEmpty() && !videos.loading && !audio.loading && !images.loading) {
                item {
                    EmptyState(
                        icon = Icons.Default.Folder,
                        title = "لا توجد وسائط",
                        message = "لم يتم العثور على ملفات فيديو أو صوت أو صور على هذا الجهاز.",
                        actionLabel = "إعادة الفحص",
                        onAction = { vm.rescan() },
                    )
                }
            }
        }
    }
}

internal fun iconFor(kind: MediaKind) = when (kind) {
    MediaKind.VIDEO -> Icons.Default.Movie
    MediaKind.AUDIO -> Icons.Default.MusicNote
    MediaKind.IMAGE -> Icons.Default.Image
}

@Composable
internal fun SquareThumb(
    model: Any?,
    modifier: Modifier = Modifier,
    videoFrameMs: Long? = null,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.Image,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp)),
    ) {
        MediaArtwork(
            model = model,
            modifier = Modifier.fillMaxSize(),
            videoFrameMs = videoFrameMs,
            fallbackIcon = fallbackIcon,
        )
    }
}