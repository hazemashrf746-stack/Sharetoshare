package com.agon.app.data

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.agon.app.core.MediaPermissions
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch

data class IndexState(
    val items: List<MediaEntry> = emptyList(),
    val loading: Boolean = false,
    val scanned: Int = 0,
    val error: String? = null,
    val lastSyncSec: Long = 0L,
)

/**
 * Unified library: indexes MediaStore once, then keeps it fresh incrementally using
 * date_modified deltas plus a cheap id-only pass to detect deletions.
 */
class LibraryRepository(private val context: Context) {

    private val indexer = MediaStoreIndexer(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _videos = MutableStateFlow(IndexState())
    private val _audio = MutableStateFlow(IndexState())
    private val _images = MutableStateFlow(IndexState())

    val videos: StateFlow<IndexState> = _videos
    val audio: StateFlow<IndexState> = _audio
    val images: StateFlow<IndexState> = _images

    private var started = false
    private var includeInternal = false
    private var observer: ContentObserver? = null
    private var scanJob: Job? = null
    private var debounceJob: Job? = null

    private fun flowFor(kind: MediaKind): MutableStateFlow<IndexState> = when (kind) {
        MediaKind.VIDEO -> _videos
        MediaKind.AUDIO -> _audio
        MediaKind.IMAGE -> _images
    }

    fun start(includeInternal: Boolean) {
        this.includeInternal = includeInternal
        if (started) return
        started = true
        registerObserver()
        fullScan()
    }

    fun rescan(includeInternal: Boolean) {
        this.includeInternal = includeInternal
        if (!MediaPermissions.hasAccess(context)) {
            for (kind in MediaKind.entries) {
                flowFor(kind).value = IndexState(error = "لم يتم منح إذن الوصول إلى الوسائط")
            }
            return
        }
        fullScan()
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L

    private fun fullScan() {
        scanJob?.cancel()
        scanJob = scope.launch {
            for (kind in MediaKind.entries) {
                val flow = flowFor(kind)
                flow.value = flow.value.copy(loading = true, error = null)
                val acc = ArrayList<MediaEntry>()
                try {
                    indexer.scan(kind, includeInternal, 0L).collect { page ->
                        acc.addAll(page)
                        flow.value = IndexState(items = acc.toList(), loading = true, scanned = acc.size)
                    }
                    val ids = indexer.queryIds(kind, includeInternal)
                    val live = acc.filter { it.id in ids }
                    flow.value = IndexState(
                        items = live,
                        loading = false,
                        scanned = live.size,
                        lastSyncSec = nowSec(),
                    )
                } catch (t: Throwable) {
                    flow.value = flow.value.copy(loading = false, error = t.message ?: "فشل الفهرسة")
                }
            }
        }
    }

    fun refreshIncremental() {
        if (!started) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(1200)
            for (kind in MediaKind.entries) {
                val flow = flowFor(kind)
                val current = flow.value
                if (current.loading) continue
                try {
                    val changed = indexer.scan(kind, includeInternal, current.lastSyncSec).toList().flatten()
                    val ids = indexer.queryIds(kind, includeInternal)
                    val byId = LinkedHashMap<Long, MediaEntry>()
                    current.items.forEach { if (it.id in ids) byId[it.id] = it }
                    changed.forEach { if (it.id in ids) byId[it.id] = it }
                    val merged = byId.values.sortedByDescending { it.dateAddedSec }
                    flow.value = current.copy(
                        items = merged,
                        loading = false,
                        scanned = merged.size,
                        lastSyncSec = nowSec(),
                        error = null,
                    )
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun registerObserver() {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                refreshIncremental()
            }
        }
        for (kind in MediaKind.entries) {
            for (volume in indexer.volumes(true)) {
                try {
                    context.contentResolver.registerContentObserver(indexer.contentUri(kind, volume), true, obs)
                } catch (_: Throwable) {
                }
            }
        }
        observer = obs
    }

    fun allEntries(): List<MediaEntry> = _videos.value.items + _audio.value.items + _images.value.items

    fun entryByUri(uri: String): MediaEntry? = allEntries().firstOrNull { it.uriString == uri }
}