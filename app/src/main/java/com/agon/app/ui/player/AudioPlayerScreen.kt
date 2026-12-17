package com.agon.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.agon.app.core.formatDuration
import com.agon.app.core.formatSpeed
import com.agon.app.data.model.MediaKind
import com.agon.app.player.PlayerManager
import com.agon.app.player.artworkUri
import com.agon.app.ui.LocalAppContainer
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.PlaybackLauncher
import com.agon.app.ui.components.MediaArtwork
import com.agon.app.viewmodel.LibraryViewModel

private val AUDIO_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

@Composable
fun AudioPlayerScreen(
    vm: LibraryViewModel,
    onBack: () -> Unit,
    onOpenCast: () -> Unit,
) {
    val isTv = LocalIsTv.current
    val container = LocalAppContainer.current
    val state by PlayerManager.state.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val settings by vm.settings.collectAsState()
    val castAvailable by container.cast.available.collectAsState()

    val request = remember { PlaybackLauncher.take() }
    var started by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(Unit) {
        if (!started) {
            started = true
            if (request != null && request.kind == MediaKind.AUDIO && request.entries.isNotEmpty()) {
                val entry = request.entries[request.index]
                val current = PlayerManager.state.value
                val alreadyLoaded = current.currentItem?.mediaId == entry.uriString &&
                    current.playbackState != Player.STATE_IDLE
                if (!alreadyLoaded) {
                    val saved = container.store.positionFor(entry.uriString)
                    val startAt = if (saved != null && saved.positionMs > 3000L &&
                        (saved.durationMs <= 0L || saved.positionMs < saved.durationMs - 5000L)
                    ) saved.positionMs else 0L
                    PlayerManager.play(request.entries, request.index, startAt, true)
                }
            }
        }
    }

    val currentItem = state.currentItem
    val uri = currentItem?.mediaId
    val isFavorite = uri != null && favorites.contains(uri)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
            }
            Text(
                text = "قيد التشغيل",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (castAvailable) {
                IconButton(onClick = onOpenCast) {
                    Icon(Icons.Default.Cast, contentDescription = "إرسال")
                }
            }
            IconButton(onClick = { showQueue = true }) {
                Icon(Icons.Default.QueueMusic, contentDescription = "قائمة الانتظار")
            }
        }

        if (currentItem == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("لا يوجد ملف صوتي قيد التشغيل", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .align(Alignment.CenterHorizontally),
        ) {
            MediaArtwork(
                model = currentItem.artworkUri(),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                fallbackIcon = Icons.Default.MusicNote,
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = currentItem.mediaMetadata.title?.toString() ?: "—",
                    style = if (isTv) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        currentItem.mediaMetadata.artist?.toString(),
                        currentItem.mediaMetadata.albumTitle?.toString(),
                    ).joinToString(" · ").ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = {
                val entry = uri?.let { vm.entryFor(it) }
                if (entry != null) vm.toggleFavorite(entry)
            }, enabled = uri != null && vm.entryFor(uri) != null) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "المفضلة",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Slider(
            value = dragPosition ?: state.positionMs.coerceAtMost(state.durationMs.coerceAtLeast(1L)).toFloat(),
            onValueChange = { value -> dragPosition = value },
            onValueChangeFinished = {
                dragPosition?.let { PlayerManager.seekTo(it.toLong()) }
                dragPosition = null
            },
            valueRange = 0f..(state.durationMs.coerceAtLeast(1L)).toFloat(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(state.positionMs), style = MaterialTheme.typography.labelMedium)
            Text(formatDuration(state.durationMs), style = MaterialTheme.typography.labelMedium)
        }

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { PlayerManager.toggleShuffle() }) {
                Icon(
                    imageVector = Icons.Default.Shuffle,
                    contentDescription = "خلط",
                    tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { PlayerManager.previous() }) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "السابق", modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { PlayerManager.seekBy(-settings.seekStepSec * 1000L) }) {
                Icon(Icons.Default.FastRewind, contentDescription = "تأخير")
            }
            IconButton(
                onClick = { PlayerManager.togglePlayPause() },
                modifier = Modifier.size(if (isTv) 80.dp else 64.dp),
            ) {
                if (state.playbackState == Player.STATE_BUFFERING) {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                } else {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "إيقاف مؤقت" else "تشغيل",
                        modifier = Modifier.size(if (isTv) 56.dp else 44.dp),
                    )
                }
            }
            IconButton(onClick = { PlayerManager.seekBy(settings.seekStepSec * 1000L) }) {
                Icon(Icons.Default.FastForward, contentDescription = "تقديم")
            }
            IconButton(onClick = { PlayerManager.next() }) {
                Icon(Icons.Default.SkipNext, contentDescription = "التالي", modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { PlayerManager.cycleRepeat() }) {
                Icon(
                    imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = "تكرار",
                    tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { showSpeed = true }) {
                Icon(Icons.Default.Speed, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(formatSpeed(state.speed))
            }
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = { showQueue = true }) {
                Icon(Icons.Default.QueueMusic, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("قائمة الانتظار (${state.queue.size})")
            }
        }

        state.error?.let { message ->
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        PlayerManager.clearError()
                        PlayerManager.playNow()
                    }) { Text("إعادة المحاولة") }
                    val entry = uri?.let { vm.entryFor(it) }
                    if (entry != null && com.agon.app.ui.MediaActions.canOpenWithOtherApp(context, entry)) {
                        TextButton(onClick = { com.agon.app.ui.MediaActions.openWithOtherApp(context, entry) }) {
                            Text("فتح بتطبيق آخر")
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    if (showQueue) {
        QueueSheet(vm = vm, onDismiss = { showQueue = false })
    }

    if (showSpeed) {
        ModalBottomSheet(onDismissRequest = { showSpeed = false }) {
            Column(Modifier.padding(16.dp)) {
                Text("سرعة التشغيل", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                AUDIO_SPEEDS.forEach { speed ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                PlayerManager.setSpeed(speed)
                                showSpeed = false
                            }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(formatSpeed(speed))
                        if (kotlin.math.abs(state.speed - speed) < 0.01f) {
                            Text("الحالية", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun QueueSheet(vm: LibraryViewModel, onDismiss: () -> Unit) {
    val state by PlayerManager.state.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSaveDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "قائمة الانتظار (${state.queue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { PlayerManager.toggleShuffle() }) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "خلط",
                        tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { PlayerManager.cycleRepeat() }) {
                    Icon(
                        imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                            Icons.Default.RepeatOne
                        } else {
                            Icons.Default.Repeat
                        },
                        contentDescription = "تكرار",
                        tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
                IconButton(onClick = {
                    PlayerManager.clearQueue()
                    onDismiss()
                }) {
                    Icon(Icons.Default.Close, contentDescription = "مسح القائمة")
                }
            }
            if (state.queue.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showSaveDialog = true }) { Text("حفظ كقائمة تشغيل") }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (state.queue.isEmpty()) {
                Text(
                    "القائمة فارغة",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(Modifier.height(420.dp)) {
                    itemsIndexed(state.queue, key = { index, item -> "${item.mediaId}#$index" }) { index, item ->
                        QueueRow(
                            item = item,
                            isCurrent = index == state.currentIndex,
                            onClick = { PlayerManager.playIndex(index) },
                            onMoveUp = { if (index > 0) PlayerManager.moveInQueue(index, index - 1) },
                            onMoveDown = {
                                if (index < state.queue.lastIndex) PlayerManager.moveInQueue(index, index + 1)
                            },
                            onRemove = { PlayerManager.removeFromQueue(index) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("حفظ قائمة الانتظار") },
            text = {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    label = { Text("اسم قائمة التشغيل") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveQueueAsPlaylist(playlistName.ifBlank { "قائمة الانتظار" })
                    showSaveDialog = false
                    playlistName = ""
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("إلغاء") }
            },
        )
    }
}

@Composable
private fun QueueRow(
    item: MediaItem,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Row(
            Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                MediaArtwork(
                    model = item.artworkUri(),
                    modifier = Modifier.fillMaxSize(),
                    fallbackIcon = Icons.Default.MusicNote,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.mediaMetadata.title?.toString() ?: "—",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.mediaMetadata.artist?.toString() ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onMoveUp) {
                Icon(Icons.Default.ArrowUpward, contentDescription = "تحريك لأعلى", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onMoveDown) {
                Icon(Icons.Default.ArrowDownward, contentDescription = "تحريك لأسفل", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, contentDescription = "إزالة", modifier = Modifier.size(18.dp))
            }
        }
    }
}