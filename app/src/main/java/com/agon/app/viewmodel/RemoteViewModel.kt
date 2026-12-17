package com.agon.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agon.app.App
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.data.model.MediaSource
import com.agon.app.player.PlayerManager
import com.agon.app.remote.DlnaDevice
import com.agon.app.remote.DlnaKind
import com.agon.app.remote.DlnaNode
import com.agon.app.remote.DlnaTransportState
import com.agon.app.remote.RemoteCredentials
import com.agon.app.remote.RemoteFile
import com.agon.app.remote.RemoteMediaTypes
import com.agon.app.remote.RemoteSessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed class ActiveRenderer(val name: String) {
    class Cast(name: String) : ActiveRenderer(name)
    class Dlna(val device: DlnaDevice) : ActiveRenderer(device.friendlyName)
}

class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    private val container = App.container(app)
    private val remote = container.remote
    private val dlna = container.dlna
    private val cast = container.cast
    private val server = container.mediaServer
    private val library = container.library

    val sessions = remote.sessions
    val hostKeyPrompt = remote.hostKeyPrompt
    val dlnaDevices = dlna.devices
    val dlnaScanning = dlna.scanning
    val dlnaError = dlna.error
    val castAvailable = cast.available
    val castRoutes = cast.routes
    val castStatus = cast.status
    val knownHostCount: Int get() = remote.knownHostCount

    private val _sessionId = MutableStateFlow<String?>(null)
    val sessionId: StateFlow<String?> = _sessionId

    private val _path = MutableStateFlow("/")
    val path: StateFlow<String> = _path

    private val _files = MutableStateFlow<List<RemoteFile>>(emptyList())
    val files: StateFlow<List<RemoteFile>> = _files

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _downloadProgress = MutableStateFlow<Float?>(null)
    val downloadProgress: StateFlow<Float?> = _downloadProgress

    private val _dlnaServer = MutableStateFlow<DlnaDevice?>(null)
    val dlnaServer: StateFlow<DlnaDevice?> = _dlnaServer

    private val _dlnaStack = MutableStateFlow<List<DlnaNode>>(emptyList())
    val dlnaStack: StateFlow<List<DlnaNode>> = _dlnaStack

    private val _dlnaNodes = MutableStateFlow<List<DlnaNode>>(emptyList())
    val dlnaNodes: StateFlow<List<DlnaNode>> = _dlnaNodes

    private val _activeRenderer = MutableStateFlow<ActiveRenderer?>(null)
    val activeRenderer: StateFlow<ActiveRenderer?> = _activeRenderer

    private val _dlnaStatus = MutableStateFlow<DlnaTransportState?>(null)
    val dlnaStatus: StateFlow<DlnaTransportState?> = _dlnaStatus

    init {
        cast.initialise()
        viewModelScope.launch { remote.events.collect { _message.value = it } }
        viewModelScope.launch {
            while (true) {
                val renderer = _activeRenderer.value
                if (renderer is ActiveRenderer.Dlna) {
                    _dlnaStatus.value = dlna.transportState(renderer.device)
                }
                delay(2000)
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun notify(text: String) {
        _message.value = text
    }

    // ---------------- SFTP ----------------

    fun connect(creds: RemoteCredentials) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            val result = remote.connect(creds)
            _loading.value = false
            result.onSuccess { info ->
                _sessionId.value = info.id
                _path.value = info.homePath
                _message.value = "تم الاتصال بـ ${info.host}"
                list()
            }.onFailure { _error.value = it.message ?: "فشل الاتصال" }
        }
    }

    fun disconnect(id: String) {
        remote.disconnect(id)
        if (_sessionId.value == id) {
            _sessionId.value = null
            _files.value = emptyList()
        }
    }

    fun openFolder(path: String) {
        _path.value = path
        list()
    }

    fun goUp() {
        val current = _path.value
        val parent = current.substringBeforeLast('/', "").ifBlank { "/" }
        _path.value = if (parent.isBlank()) "/" else parent
        list()
    }

    fun refresh() = list()

    private fun list() {
        val id = _sessionId.value ?: return
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            remote.list(id, _path.value)
                .onSuccess { _files.value = it }
                .onFailure { _error.value = it.message ?: "تعذّر قراءة المجلد" }
            _loading.value = false
        }
    }

    fun entryFor(file: RemoteFile): MediaEntry? {
        val id = _sessionId.value ?: return null
        return RemoteMediaTypes.toEntry(file, id)
    }

    /** Streams directly over SFTP (no full download) or downloads to the cache first. */
    fun playRemote(file: RemoteFile, downloadFirst: Boolean, onReady: (MediaEntry) -> Unit) {
        val entry = entryFor(file) ?: run {
            _message.value = "صيغة الملف غير مدعومة"
            return
        }
        val id = _sessionId.value ?: return
        if (!downloadFirst) {
            onReady(entry)
            return
        }
        viewModelScope.launch {
            _loading.value = true
            _downloadProgress.value = 0f
            val result = remote.download(id, file.path) { done, total ->
                _downloadProgress.value = if (total > 0) done.toFloat() / total else 0f
            }
            _loading.value = false
            _downloadProgress.value = null
            result.onSuccess { cached ->
                onReady(
                    entry.copy(
                        uriString = Uri.fromFile(cached).toString(),
                        source = MediaSource.LOCAL,
                        path = cached.absolutePath,
                    ),
                )
            }.onFailure { _error.value = it.message ?: "فشل التنزيل" }
        }
    }

    fun resolveHostKey(accept: Boolean) = remote.resolveHostKeyPrompt(accept)

    fun forgetKnownHosts() {
        remote.forgetKnownHosts()
        _message.value = "تم مسح مفاتيح المضيفين المحفوظة"
    }

    // ---------------- DLNA ----------------

    fun scanDlna() {
        viewModelScope.launch { dlna.discover() }
    }

    fun browseDlna(server: DlnaDevice, node: DlnaNode?) {
        viewModelScope.launch {
            _loading.value = true
            _dlnaServer.value = server
            if (node == null) _dlnaStack.value = emptyList()
            val objectId = node?.id ?: "0"
            dlna.browse(server, objectId)
                .onSuccess { nodes ->
                    _dlnaNodes.value = nodes
                    if (node != null) _dlnaStack.value = _dlnaStack.value + node
                }
                .onFailure { _error.value = it.message ?: "تعذّر التصفح" }
            _loading.value = false
        }
    }

    fun dlnaUp() {
        val stack = _dlnaStack.value
        val server = _dlnaServer.value ?: return
        if (stack.isEmpty()) {
            _dlnaServer.value = null
            _dlnaNodes.value = emptyList()
            return
        }
        val parent = if (stack.size >= 2) stack[stack.size - 2] else null
        _dlnaStack.value = stack.dropLast(1)
        viewModelScope.launch {
            _loading.value = true
            dlna.browse(server, parent?.id ?: "0")
                .onSuccess { _dlnaNodes.value = it }
                .onFailure { _error.value = it.message }
            _loading.value = false
        }
    }

    /** Plays a file that lives on a DLNA server, streamed over HTTP. */
    fun playDlnaNode(node: DlnaNode, onReady: (MediaEntry) -> Unit) {
        val url = node.url ?: run {
            _message.value = "لا يوجد رابط تشغيل لهذا العنصر"
            return
        }
        val kind = when {
            node.mimeType?.startsWith("video/") == true -> MediaKind.VIDEO
            node.mimeType?.startsWith("audio/") == true -> MediaKind.AUDIO
            node.mimeType?.startsWith("image/") == true -> MediaKind.IMAGE
            else -> null
        } ?: run {
            _message.value = "نوع الملف غير مدعوم للتشغيل"
            return
        }
        onReady(
            MediaEntry(
                id = node.id.hashCode().toLong(),
                uriString = url,
                kind = kind,
                title = node.title,
                displayName = node.title,
                mimeType = node.mimeType,
                size = node.size,
                durationMs = node.durationMs,
                width = 0,
                height = 0,
                dateAddedSec = 0L,
                dateModifiedSec = 0L,
                bucket = _dlnaServer.value?.friendlyName.orEmpty(),
                path = null,
                source = MediaSource.REMOTE,
            ),
        )
    }

    // ---------------- renderers ----------------

    fun connectCast(routeId: String) {
        val ok = cast.connect(routeId)
        if (!ok) _message.value = "تعذّر الاتصال بجهاز الإرسال"
    }

    fun currentPlayable(): MediaEntry? {
        val item = PlayerManager.state.value.currentItem ?: return null
        val uri = item.mediaId
        library.entryByUri(uri)?.let { return it }
        return MediaEntry(
            id = uri.hashCode().toLong(),
            uriString = uri,
            kind = PlayerManager.state.value.isCurrentVideo.let { if (it) MediaKind.VIDEO else MediaKind.AUDIO },
            title = item.mediaMetadata.title?.toString() ?: "ملف",
            displayName = item.mediaMetadata.title?.toString() ?: "ملف",
            mimeType = item.localConfiguration?.mimeType,
            size = 0L,
            durationMs = 0L,
            width = 0,
            height = 0,
            dateAddedSec = 0L,
            dateModifiedSec = 0L,
            bucket = "",
            path = null,
            source = MediaSource.LOCAL,
        )
    }

    fun sendToRenderer(entry: MediaEntry, renderer: ActiveRenderer) {
        viewModelScope.launch {
            _loading.value = true
            val localUri = resolvePlayableUri(entry)
            if (localUri == null) {
                _message.value = "تعذّر تجهيز الملف للإرسال"
                _loading.value = false
                return@launch
            }
            val url = server.start(localUri, entry.mimeType, entry.displayName)
            if (url == null) {
                _message.value = "تعذّر تشغيل البث المحلي — تأكد من الاتصال بالشبكة نفسها"
                _loading.value = false
                return@launch
            }
            val ok = when (renderer) {
                is ActiveRenderer.Cast -> cast.load(url, entry.title, entry.mimeType, 0L, true)
                is ActiveRenderer.Dlna -> {
                    val set = dlna.setUri(renderer.device, url, entry.title, entry.mimeType)
                    set.isSuccess && dlna.play(renderer.device).isSuccess
                }
            }
            if (ok) {
                _activeRenderer.value = renderer
                _message.value = "جارٍ الإرسال إلى ${renderer.name}"
            } else {
                server.stop()
                _message.value = "تعذّر الإرسال إلى ${renderer.name}"
            }
            _loading.value = false
        }
    }

    private suspend fun resolvePlayableUri(entry: MediaEntry): Uri? {
        if (entry.source == MediaSource.LOCAL) return entry.uri
        val sessionId = entry.remoteSessionId ?: return null
        val remotePath = entry.remotePath ?: return null
        val cached = remote.cachedDownload(sessionId, remotePath)
        if (cached != null) {
            return com.agon.app.remote.LocalMediaServer.contentUriForFile(getApplication(), cached)
        }
        val downloaded = remote.download(sessionId, remotePath) { _, _ -> }.getOrNull() ?: return null
        return com.agon.app.remote.LocalMediaServer.contentUriForFile(getApplication(), downloaded)
    }

    fun rendererPlay() {
        when (val renderer = _activeRenderer.value) {
            is ActiveRenderer.Cast -> cast.play()
            is ActiveRenderer.Dlna -> viewModelScope.launch { dlna.play(renderer.device) }
            null -> Unit
        }
    }

    fun rendererPause() {
        when (val renderer = _activeRenderer.value) {
            is ActiveRenderer.Cast -> cast.pause()
            is ActiveRenderer.Dlna -> viewModelScope.launch { dlna.pause(renderer.device) }
            null -> Unit
        }
    }

    fun rendererSeek(positionMs: Long) {
        when (val renderer = _activeRenderer.value) {
            is ActiveRenderer.Cast -> cast.seek(positionMs)
            is ActiveRenderer.Dlna -> viewModelScope.launch { dlna.seek(renderer.device, positionMs) }
            null -> Unit
        }
    }

    fun rendererStop() {
        when (val renderer = _activeRenderer.value) {
            is ActiveRenderer.Cast -> {
                cast.stop()
                cast.disconnect()
            }

            is ActiveRenderer.Dlna -> viewModelScope.launch { dlna.stop(renderer.device) }
            null -> Unit
        }
        server.stop()
        _activeRenderer.value = null
        _dlnaStatus.value = null
    }

    fun rendererVolume(fraction: Float) {
        when (val renderer = _activeRenderer.value) {
            is ActiveRenderer.Cast -> cast.setVolume(fraction)
            is ActiveRenderer.Dlna -> viewModelScope.launch { dlna.setVolume(renderer.device, (fraction * 100).toInt()) }
            null -> Unit
        }
    }

    fun castVolume(fraction: Float) = cast.setVolume(fraction)

    fun castMute(muted: Boolean) = cast.setMuted(muted)

    fun disconnectCast() {
        cast.disconnect()
        if (_activeRenderer.value is ActiveRenderer.Cast) {
            server.stop()
            _activeRenderer.value = null
        }
    }

    fun refreshCastStatus() = cast.refresh()

    override fun onCleared() {
        super.onCleared()
        server.stop()
    }

    companion object {
        fun isRenderer(device: DlnaDevice): Boolean =
            device.kind == DlnaKind.RENDERER && device.supportsTransport
    }
}