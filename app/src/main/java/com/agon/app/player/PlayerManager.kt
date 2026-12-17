package com.agon.app.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.agon.app.App
import com.agon.app.data.AppStore
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.data.model.RecentEntry
import com.agon.app.data.model.StoredQueue
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val currentIndex: Int = -1,
    val currentItem: MediaItem? = null,
    val queue: List<MediaItem> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val videoSize: VideoSize? = null,
    val tracks: Tracks = Tracks.EMPTY,
    val cues: List<Cue> = emptyList(),
    val error: String? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val isCurrentVideo: Boolean = false,
)

/**
 * Thin, app-scoped wrapper around the MediaController that talks to [PlaybackService].
 * All player calls happen on the main thread; file, network and decoding work stays inside
 * the service's own threads.
 */
object PlayerManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var store: AppStore? = null
    private var pendingPlay: (() -> Unit)? = null
    private var ticker: Job? = null

    private var lastSavedUri: String? = null
    private var lastKnownPosition: Long = 0L
    private var lastSaveTime: Long = 0L
    private var lastRecentUri: String? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    private val seekCommand = SessionCommand(PlaybackService.ACTION_SEEK_MODE, Bundle.EMPTY)
    private val subtitleCommand = SessionCommand(PlaybackService.ACTION_ADD_SUBTITLE, Bundle.EMPTY)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                    Player.EVENT_AVAILABLE_COMMANDS_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_TRACKS_CHANGED,
                    Player.EVENT_VIDEO_SIZE_CHANGED,
                    Player.EVENT_PLAYER_ERROR,
                )
            ) {
                refreshAll()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.value = _state.value.copy(error = describeError(error))
        }

        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
            _state.value = _state.value.copy(cues = cueGroup.cues)
        }
    }

    fun connect(context: Context) {
        if (future != null) return
        val app = context.applicationContext
        store = App.container(app).store
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            try {
                val c = f.get()
                controller = c
                c.addListener(listener)
                _state.value = _state.value.copy(connected = true)
                refreshAll()
                startTicker()
                pendingPlay?.invoke()
                pendingPlay = null
                scope.launch { restoreQueueIfEmpty() }
            } catch (t: Throwable) {
                future = null
                _state.value = _state.value.copy(connected = false, error = "تعذّر الاتصال بخدمة التشغيل")
            }
        }, ContextCompat.getMainExecutor(app))
    }

    fun release() {
        ticker?.cancel()
        ticker = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        future = null
        _state.value = PlayerUiState()
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) {
            block(c)
        } else {
            pendingPlay = { controller?.let(block) }
        }
    }

    // ---------------- transport ----------------

    fun play(entries: List<MediaEntry>, index: Int = 0, startMs: Long = 0L, playWhenReady: Boolean = true) {
        if (entries.isEmpty()) return
        val items = entries.map { it.toMediaItem() }
        playItems(items, index.coerceIn(0, entries.lastIndex), startMs, playWhenReady)
    }

    fun playItems(items: List<MediaItem>, index: Int, startMs: Long, playWhenReady: Boolean) {
        if (items.isEmpty()) return
        withController { c ->
            c.setMediaItems(items, index.coerceIn(0, items.lastIndex), startMs)
            c.prepare()
            c.playWhenReady = playWhenReady
            _state.value = _state.value.copy(error = null)
        }
    }

    fun togglePlayPause() = withController { c ->
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            c.play()
        }
    }

    fun pause() = withController { it.pause() }

    fun playNow() = withController { c ->
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
        c.play()
    }

    fun setVideoSurfaceView(view: android.view.SurfaceView?) {
        controller?.setVideoSurfaceView(view)
    }

    fun clearVideoSurfaceView(view: android.view.SurfaceView) {
        controller?.clearVideoSurfaceView(view)
    }

    fun selectTextTrackByLabel(label: String): Boolean {
        val c = controller ?: return false
        c.currentTracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                if (group.getTrackFormat(trackIndex).label == label) {
                    selectTrack(C.TRACK_TYPE_TEXT, groupIndex, trackIndex)
                    return true
                }
            }
        }
        return false
    }

    fun seekTo(positionMs: Long) = withController { c ->
        val duration = c.duration
        val target = if (duration > 0) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        c.seekTo(target)
    }

    fun seekBy(deltaMs: Long) = withController { c ->
        val duration = c.duration
        val target = (c.currentPosition + deltaMs).coerceAtLeast(0L)
        c.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
    }

    fun next() = withController { c ->
        if (c.hasNextMediaItem()) c.seekToNextMediaItem()
    }

    fun previous() = withController { c ->
        if (c.currentPosition > 3000L || !c.hasPreviousMediaItem()) c.seekTo(0L)
        else c.seekToPreviousMediaItem()
    }

    fun playIndex(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekTo(index, 0L)
            c.play()
        }
    }

    fun setSpeed(speed: Float) = withController { c ->
        c.playbackParameters = PlaybackParameters(speed)
    }

    fun toggleShuffle() = withController { c -> c.shuffleModeEnabled = !c.shuffleModeEnabled }

    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun retry() = withController { c ->
        c.clearMediaItems()
        _state.value = _state.value.copy(error = null)
    }

    fun stopAndClear() = withController { c ->
        c.stop()
        c.clearMediaItems()
    }

    fun setSeekExact(exact: Boolean) {
        controller?.sendCustomCommand(seekCommand, Bundle().apply { putBoolean("exact", exact) })
    }

    fun addSubtitle(uri: String, mimeType: String?, label: String?, language: String?) {
        controller?.sendCustomCommand(
            subtitleCommand,
            Bundle().apply {
                putString("uri", uri)
                putString("mime", mimeType)
                putString("label", label)
                putString("language", language)
            },
        )
    }

    fun selectTrack(type: Int, groupIndex: Int, trackIndex: Int) = withController { c ->
        val group = c.currentTracks.groups.getOrNull(groupIndex) ?: return@withController
        val params = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
        c.trackSelectionParameters = params
    }

    fun disableTrackType(type: Int) = withController { c ->
        val builder = c.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, true)
        c.currentTracks.groups
            .filter { it.type == type }
            .forEach { builder.clearOverridesOfType(it.mediaTrackGroup.type) }
        c.trackSelectionParameters = builder.build()
    }

    // ---------------- queue ----------------

    fun addToQueue(entries: List<MediaEntry>) = withController { c ->
        if (entries.isEmpty()) return@withController
        c.addMediaItems(entries.map { it.toMediaItem() })
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
    }

    fun addNext(entries: List<MediaEntry>) = withController { c ->
        if (entries.isEmpty()) return@withController
        val index = (c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount)
        c.addMediaItems(index, entries.map { it.toMediaItem() })
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
    }

    fun removeFromQueue(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    fun moveInQueue(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount && from != to) {
            c.moveMediaItem(from, to)
        }
    }

    fun clearQueue() = withController { c ->
        c.clearMediaItems()
        c.stop()
    }

    fun currentQueue(): List<MediaItem> = controller?.let { c ->
        (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
    } ?: emptyList()

    fun saveQueueSnapshot() {
        val c = controller ?: return
        val s = store ?: return
        scope.launch {
            val items = (0 until c.mediaItemCount).map { index ->
                val item = c.getMediaItemAt(index)
                MediaEntry(
                    id = item.mediaId.hashCode().toLong(),
                    uriString = item.mediaId,
                    kind = item.kind(),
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
                ).toStored()
            }
            s.saveQueue(
                StoredQueue(
                    items = items,
                    index = c.currentMediaItemIndex.coerceAtLeast(0),
                    positionMs = c.currentPosition.coerceAtLeast(0L),
                    shuffle = c.shuffleModeEnabled,
                    repeatMode = c.repeatMode,
                ),
            )
        }
    }

    private suspend fun restoreQueueIfEmpty() {
        val c = controller ?: return
        val s = store ?: return
        if (c.mediaItemCount > 0) return
        val saved = s.queue.first() ?: return
        if (saved.items.isEmpty()) return
        val entries = saved.items.map { it.toEntry() }
        c.setMediaItems(entries.map { it.toMediaItem() }, saved.index.coerceIn(0, entries.lastIndex), saved.positionMs)
        c.shuffleModeEnabled = saved.shuffle
        c.repeatMode = saved.repeatMode
        c.prepare()
        c.playWhenReady = false
        refreshAll()
    }

    // ---------------- state ----------------

    private fun refreshAll() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
        val duration = c.duration
        _state.value = _state.value.copy(
            connected = true,
            isPlaying = c.isPlaying,
            playbackState = c.playbackState,
            currentIndex = c.currentMediaItemIndex,
            currentItem = c.currentMediaItem,
            queue = queue,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = if (duration > 0) duration else 0L,
            bufferedMs = c.bufferedPosition.coerceAtLeast(0L),
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            speed = c.playbackParameters.speed,
            videoSize = c.videoSize,
            tracks = c.currentTracks,
            hasNext = c.hasNextMediaItem(),
            hasPrevious = c.hasPreviousMediaItem(),
            isCurrentVideo = c.currentMediaItem?.kind() == MediaKind.VIDEO,
        )
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val c = controller
                if (c != null) {
                    if (c.isPlaying) {
                        _state.value = _state.value.copy(
                            positionMs = c.currentPosition.coerceAtLeast(0L),
                            bufferedMs = c.bufferedPosition.coerceAtLeast(0L),
                            durationMs = if (c.duration > 0) c.duration else _state.value.durationMs,
                        )
                    }
                    persistProgress(c)
                }
                delay(200)
            }
        }
    }

    private suspend fun persistProgress(c: MediaController) {
        val s = store ?: return
        val item = c.currentMediaItem ?: return
        val uri = item.mediaId
        val position = c.currentPosition
        val duration = c.duration
        if (uri != lastSavedUri) {
            val previous = lastSavedUri
            val previousPosition = lastKnownPosition
            lastSavedUri = uri
            lastKnownPosition = position
            if (previous != null && previousPosition > 3000L) {
                s.savePosition(previous, previousPosition, 0L)
            }
            saveQueueSnapshot()
        } else {
            lastKnownPosition = position
        }
        if (c.isPlaying && uri != lastRecentUri) {
            lastRecentUri = uri
            s.addRecent(
                RecentEntry(
                    uri = uri,
                    kind = item.kind().name,
                    title = item.mediaMetadata.title?.toString() ?: uri,
                    artist = item.mediaMetadata.artist?.toString(),
                    albumId = 0L,
                    lastPlayedMs = System.currentTimeMillis(),
                    positionMs = position,
                ),
            )
        }
        val now = System.currentTimeMillis()
        if (now - lastSaveTime > 5000L) {
            lastSaveTime = now
            if (position > 3000L && (duration <= 0L || position < duration - 5000L)) {
                s.savePosition(uri, position, duration)
            }
        }
    }

    fun describeError(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "الملف غير موجود أو تم نقله"
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "لا يوجد إذن للوصول إلى الملف"
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        -> "ترميز غير مدعوم على هذا الجهاز"
        PlaybackException.ERROR_CODE_DECODING_FAILED -> "فشل فك الترميز"
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT,
        -> "انقطع الاتصال بالخادم البعيد"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        -> "استجابة غير صالحة من الخادم"
        PlaybackException.ERROR_CODE_REMOTE_ERROR -> "خطأ في الجلسة البعيدة"
        else -> error.cause?.message ?: "خطأ في التشغيل (${error.errorCodeName})"
    }

    fun hasVideoTrack(): Boolean = controller?.currentTracks?.containsType(C.TRACK_TYPE_VIDEO) == true

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }
}