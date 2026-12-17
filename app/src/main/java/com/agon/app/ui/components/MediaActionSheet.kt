package com.agon.app.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agon.app.core.formatDateTime
import com.agon.app.core.formatDuration
import com.agon.app.core.formatFileSize
import com.agon.app.core.formatResolution
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.data.model.MediaSource
import com.agon.app.player.PlayerManager
import com.agon.app.ui.MediaActions
import com.agon.app.viewmodel.LibraryViewModel

@Composable
fun MediaActionSheet(
    entry: MediaEntry,
    vm: LibraryViewModel,
    onDismiss: () -> Unit,
    onPlay: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val favorites by vm.favorites.collectAsState()
    val isFavorite = favorites.contains(entry.uriString)
    var showPlaylists by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        vm.onDeleteConfirmed(result.resultCode == Activity.RESULT_OK)
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        entry.artist,
                        entry.album,
                        if (entry.durationMs > 0) formatDuration(entry.durationMs) else null,
                        formatFileSize(context, entry.size),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))

            if (onPlay != null) {
                ListItem(
                    headlineContent = { Text(if (entry.kind == MediaKind.IMAGE) "عرض" else "تشغيل") },
                    leadingContent = { Icon(Icons.Default.PlayArrow, null) },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onPlay()
                    },
                )
            }
            if (entry.kind != MediaKind.IMAGE && entry.source == MediaSource.LOCAL) {
                ListItem(
                    headlineContent = { Text("تشغيل التالي") },
                    leadingContent = { Icon(Icons.Default.QueuePlayNext, null) },
                    modifier = Modifier.clickable {
                        PlayerManager.addNext(listOf(entry))
                        vm.showMessage("سيتم التشغيل بعد الملف الحالي")
                        onDismiss()
                    },
                )
                ListItem(
                    headlineContent = { Text("إضافة إلى قائمة الانتظار") },
                    leadingContent = { Icon(Icons.Default.QueueMusic, null) },
                    modifier = Modifier.clickable {
                        PlayerManager.addToQueue(listOf(entry))
                        vm.showMessage("تمت الإضافة إلى قائمة الانتظار")
                        onDismiss()
                    },
                )
            }
            ListItem(
                headlineContent = { Text("إضافة إلى قائمة تشغيل") },
                leadingContent = { Icon(Icons.Default.PlaylistAdd, null) },
                modifier = Modifier.clickable { showPlaylists = true },
            )
            ListItem(
                headlineContent = { Text(if (isFavorite) "إزالة من المفضلة" else "إضافة إلى المفضلة") },
                leadingContent = {
                    Icon(if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null)
                },
                modifier = Modifier.clickable {
                    vm.toggleFavorite(entry)
                    onDismiss()
                },
            )
            ListItem(
                headlineContent = { Text("معلومات الملف") },
                leadingContent = { Icon(Icons.Default.Info, null) },
                modifier = Modifier.clickable { showInfo = true },
            )
            if (MediaActions.canShare(entry)) {
                ListItem(
                    headlineContent = { Text("مشاركة") },
                    leadingContent = { Icon(Icons.Default.Share, null) },
                    modifier = Modifier.clickable {
                        MediaActions.share(context, entry)
                        onDismiss()
                    },
                )
            }
            if (MediaActions.canOpenWithOtherApp(context, entry)) {
                ListItem(
                    headlineContent = { Text("فتح بتطبيق آخر") },
                    leadingContent = { Icon(Icons.Default.OpenInNew, null) },
                    modifier = Modifier.clickable {
                        MediaActions.openWithOtherApp(context, entry)
                        onDismiss()
                    },
                )
            }
            if (entry.source == MediaSource.LOCAL) {
                ListItem(
                    headlineContent = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                    leadingContent = {
                        Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                    },
                    modifier = Modifier.clickable { confirmDelete = true },
                )
            }
        }
    }

    if (showPlaylists) {
        AddToPlaylistDialog(
            entries = listOf(entry),
            vm = vm,
            onDismiss = { showPlaylists = false },
            onDone = onDismiss,
        )
    }

    if (showInfo) {
        EntryInfoSheet(entry = entry, onDismiss = { showInfo = false })
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف الملف؟") },
            text = { Text("سيتم حذف «${entry.displayName}» نهائيًا من الجهاز.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteWithConsent(
                        entry = entry,
                        requestPermission = { sender ->
                            deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        },
                        onDone = { },
                    )
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun AddToPlaylistDialog(
    entries: List<MediaEntry>,
    vm: LibraryViewModel,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
) {
    val playlists by vm.playlists.collectAsState()
    var newName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة إلى قائمة تشغيل") },
        text = {
            Column {
                if (playlists.isEmpty() && !creating) {
                    Text("لا توجد قوائم تشغيل بعد", style = MaterialTheme.typography.bodyMedium)
                }
                LazyColumn(Modifier.height(220.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        ListItem(
                            headlineContent = { Text(playlist.name) },
                            supportingContent = { Text("${playlist.items.size} عنصر") },
                            modifier = Modifier.clickable {
                                vm.addToPlaylist(playlist.id, entries)
                                onDismiss()
                                onDone()
                            },
                        )
                    }
                }
                if (creating) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("اسم القائمة الجديدة") },
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = {
                    if (newName.isNotBlank()) {
                        vm.createPlaylist(newName, entries)
                        onDismiss()
                        onDone()
                    }
                }) { Text("إنشاء وإضافة") }
            } else {
                TextButton(onClick = { creating = true }) { Text("قائمة جديدة") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
fun EntryInfoSheet(entry: MediaEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            InfoRow("الملف", entry.displayName)
            InfoRow("النوع", when (entry.kind) {
                MediaKind.VIDEO -> "فيديو"
                MediaKind.AUDIO -> "صوت"
                MediaKind.IMAGE -> "صورة"
            })
            InfoRow("الصيغة", entry.mimeType ?: "غير معروفة")
            InfoRow("الحجم", formatFileSize(context, entry.size))
            if (entry.durationMs > 0) InfoRow("المدة", formatDuration(entry.durationMs))
            if (entry.width > 0 && entry.height > 0) InfoRow("الأبعاد", formatResolution(entry.width, entry.height))
            entry.artist?.let { InfoRow("الفنان", it) }
            entry.album?.let { InfoRow("الألبوم", it) }
            if (entry.folderName.isNotBlank()) InfoRow("المجلد", entry.folderName)
            if (entry.path != null) InfoRow("المسار", entry.path)
            InfoRow("تاريخ الإضافة", formatDateTime(context, entry.dateAddedSec))
            InfoRow("تاريخ التعديل", formatDateTime(context, entry.dateModifiedSec))
            Spacer(Modifier.height(24.dp))
        }
    }
}