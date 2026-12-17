package com.agon.app.viewmodel

import android.app.Application
import android.content.IntentSender
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agon.app.App
import com.agon.app.core.MediaPermissions
import com.agon.app.data.model.AppSettings
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.data.model.PlaybackPosition
import com.agon.app.data.model.Playlist
import com.agon.app.data.model.RecentEntry
import com.agon.app.player.PlayerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val container = App.container(app)
    val store = container.store
    val library = container.library
    val capabilities = container.capabilities
    val subtitles = container.subtitles
    val appContext: android.content.Context = app.applicationContext

    val videos = library.videos
    val audio = library.audio
    val images = library.images

    val settings: StateFlow<AppSettings> =
        store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val favorites: StateFlow<Set<String>> =
        store.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val playlists: StateFlow<List<Playlist>> =
        store.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recents: StateFlow<List<RecentEntry>> =
        store.recents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val positions: StateFlow<Map<String, PlaybackPosition>> =
        store.positions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _permissionsGranted = MutableStateFlow(MediaPermissions.hasAccess(app))
    val permissionsGranted: StateFlow<Boolean> = _permissionsGranted

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    init {
        viewModelScope.launch {
            if (_permissionsGranted.value) library.start(settings.value.includeInternal)
        }
    }

    fun refreshPermissions() {
        val granted = MediaPermissions.hasAccess(getApplication())
        _permissionsGranted.value = granted
        if (granted) library.start(settings.value.includeInternal)
    }

    fun rescan() {
        library.rescan(settings.value.includeInternal)
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }

    // ---- favourites ----
    fun isFavorite(entry: MediaEntry): Boolean = favorites.value.contains(entry.uriString)

    fun toggleFavorite(entry: MediaEntry) {
        viewModelScope.launch { store.toggleFavorite(entry.uriString) }
    }

    // ---- playlists ----
    fun createPlaylist(name: String, entries: List<MediaEntry> = emptyList()) {
        viewModelScope.launch {
            store.createPlaylist(name, entries.map { it.toStored() })
            showMessage("تم إنشاء قائمة التشغيل")
        }
    }

    fun addToPlaylist(playlistId: String, entries: List<MediaEntry>) {
        viewModelScope.launch {
            store.addToPlaylist(playlistId, entries.map { it.toStored() })
            showMessage("تمت الإضافة إلى قائمة التشغيل")
        }
    }

    fun renamePlaylist(id: String, name: String) {
        viewModelScope.launch { store.renamePlaylist(id, name) }
    }

    fun deletePlaylist(id: String) {
        viewModelScope.launch { store.deletePlaylist(id) }
    }

    fun removeFromPlaylist(id: String, uri: String) {
        viewModelScope.launch { store.removeFromPlaylist(id, uri) }
    }

    fun reorderPlaylist(id: String, from: Int, to: Int) {
        viewModelScope.launch { store.reorderPlaylist(id, from, to) }
    }

    fun saveQueueAsPlaylist(name: String) {
        val items = PlayerManager.currentQueue().map { item ->
            MediaEntry(
                id = item.mediaId.hashCode().toLong(),
                uriString = item.mediaId,
                kind = item.let {
                    if (it.mediaMetadata.mediaType == androidx.media3.common.MediaMetadata.MEDIA_TYPE_VIDEO) {
                        MediaKind.VIDEO
                    } else {
                        MediaKind.AUDIO
                    }
                },
                title = item.mediaMetadata.title?.toString() ?: item.mediaId,
                displayName = item.mediaMetadata.title?.toString() ?: "",
                mimeType = item.localConfiguration?.mimeType,
                size = 0L,
                durationMs = 0L,
                width = 0,
                height = 0,
                dateAddedSec = 0L,
                dateModifiedSec = 0L,
                bucket = "",
                path = null,
                artist = item.mediaMetadata.artist?.toString(),
                album = item.mediaMetadata.albumTitle?.toString(),
            )
        }
        viewModelScope.launch {
            store.createPlaylist(name, items.map { it.toStored() })
            showMessage("تم حفظ قائمة الانتظار")
        }
    }

    // ---- history ----
    fun clearHistory() {
        viewModelScope.launch {
            store.clearRecents()
            store.clearPositions()
            showMessage("تم مسح السجل")
        }
    }

    fun removeRecent(uri: String) {
        viewModelScope.launch { store.removeRecent(uri) }
    }

    // ---- settings ----
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val before = settings.value.includeInternal
            store.updateSettings(transform)
            val after = store.currentSettings().includeInternal
            if (before != after && _permissionsGranted.value) library.rescan(after)
        }
    }

    // ---- deletion ----
    fun deleteEntry(
        entry: MediaEntry,
        requestPermission: (IntentSender) -> Unit,
        onDone: (Boolean) -> Unit,
    ) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            try {
                val rows = resolver.delete(entry.uri, null, null)
                onDone(rows > 0)
                library.refreshIncremental()
            } catch (security: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && security is android.app.RecoverableSecurityException) {
                    requestPermission(security.userAction.actionIntent.intentSender)
                } else {
                    showMessage("تعذّر حذف الملف")
                    onDone(false)
                }
            } catch (_: Throwable) {
                showMessage("تعذّر حذف الملف")
                onDone(false)
            }
        }
    }

    fun deleteWithConsent(entry: MediaEntry, requestPermission: (IntentSender) -> Unit, onDone: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            deleteEntry(entry, requestPermission, onDone)
            return
        }
        try {
            val sender = MediaStore.createDeleteRequest(
                getApplication<Application>().contentResolver,
                listOf(entry.uri),
            ).intentSender
            requestPermission(sender)
        } catch (_: Throwable) {
            deleteEntry(entry, requestPermission, onDone)
        }
    }

    fun onDeleteConfirmed(success: Boolean) {
        if (success) {
            showMessage("تم الحذف")
            library.refreshIncremental()
        } else {
            showMessage("لم يتم الحذف")
        }
    }

    fun entryFor(uri: String): MediaEntry? = library.entryByUri(uri)
}