package com.agon.app.ui.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import com.agon.app.core.ContainerSupport
import com.agon.app.core.SubtitleFormats
import com.agon.app.core.formatBitrate
import com.agon.app.core.formatDuration
import com.agon.app.core.formatFileSize
import com.agon.app.core.formatResolution
import com.agon.app.core.formatSpeed
import com.agon.app.data.model.AppSettings
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.data.model.MediaSource
import com.agon.app.player.LanguageNames
import com.agon.app.player.PlayerManager
import com.agon.app.player.PlayerUiState
import com.agon.app.player.SubtitleHelper
import com.agon.app.player.ThumbnailPreviewer
import com.agon.app.ui.LocalAppContainer
import com.agon.app.ui.LocalHasTouch
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.LocalPlayerHost
import com.agon.app.ui.MediaActions
import com.agon.app.ui.PlaybackLauncher
import com.agon.app.ui.components.InfoRow
import com.agon.app.viewmodel.LibraryViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private data class GestureIndicator(val kind: Int, val value: Long, val max: Long, val fraction: Float)

@Composable
fun VideoPlayerScreen(
    vm: LibraryViewModel,
    onBack: () -> Unit,
    onOpenCast: () -> Unit,
) {
    val context = LocalContext.current
    val host = LocalPlayerHost.current
    val isTv = LocalIsTv.current
    val hasTouch = LocalHasTouch.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val state by PlayerManager.state.collectAsState()
    val settings by vm.settings.collectAsState()
    val castAvailable by container.cast.available.collectAsState()

    val request = remember { PlaybackLauncher.take() }
    if (request == null || request.kind != MediaKind.VIDEO || request.entries.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("لا يوجد فيديو للتشغيل", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBack) { Text("رجوع") }
            }
        }
        return
    }

    val entry = request.entries[request.index]
    val currentEntry = remember(state.currentItem?.mediaId) {
        request.entries.firstOrNull { it.uriString == state.currentItem?.mediaId } ?: entry
    }
    val inPip = host?.isInPip == true
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    val previewer = remember { ThumbnailPreviewer(context) }

    var started by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableStateOf(0L) }
    var previewBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var resumeChoice by remember { mutableStateOf<Long?>(null) }
    var indicator by remember { mutableStateOf<GestureIndicator?>(null) }
    var subtitleCandidates by remember { mutableStateOf<List<SubtitleHelper.Candidate>>(emptyList()) }
    var subtitleMessage by remember { mutableStateOf<String?>(null) }
    var lastInteraction by remember { mutableStateOf(0L) }
    var leavingForCast by remember { mutableStateOf(false) }

    val surfaceView = remember { SurfaceView(context) }

    fun loadSubtitle(uri: Uri, name: String, mime: String?, language: String?) {
        if (mime.isNullOrBlank()) {
            subtitleMessage = "صيغة ملف الترجمة غير مدعومة"
            return
        }
        scope.launch {
            val prepared = container.subtitles.prepare(uri, name)
            if (prepared == null) {
                subtitleMessage = "تعذّر قراءة ملف الترجمة"
            } else {
                PlayerManager.addSubtitle(prepared.toString(), mime, name, language)
                subtitleMessage = "تم تحميل $name"
                var tries = 0
                while (tries < 8 && !PlayerManager.selectTextTrackByLabel(name)) {
                    delay(300)
                    tries++
                }
            }
        }
    }

    // ---- start playback, honouring the saved position ----
    LaunchedEffect(entry.uriString) {
        if (!started) {
            started = true
            val current = PlayerManager.state.value
            val alreadyLoaded = current.currentItem?.mediaId == entry.uriString &&
                current.playbackState != Player.STATE_IDLE
            if (!alreadyLoaded) {
                val saved = container.store.positionFor(entry.uriString)
                val usable = saved != null && saved.positionMs > 5000L &&
                    (saved.durationMs <= 0L || saved.positionMs < saved.durationMs - 5000L)
                when {
                    !usable -> PlayerManager.play(request.entries, request.index, request.startMs, true)
                    settings.resumeMode == "resume" ->
                        PlayerManager.play(request.entries, request.index, saved!!.positionMs, true)

                    settings.resumeMode == "restart" ->
                        PlayerManager.play(request.entries, request.index, 0L, true)

                    else -> {
                        resumeChoice = saved!!.positionMs
                        PlayerManager.play(request.entries, request.index, 0L, false)
                    }
                }
            }
        }
    }

    // Looking for side-car subtitles only happens when the tracks sheet is opened.
    LaunchedEffect(showTracks, currentEntry.uriString) {
        if (showTracks && subtitleCandidates.isEmpty()) {
            subtitleCandidates = container.subtitles.findRelated(currentEntry)
        }
    }

    DisposableEffect(surfaceView) {
        PlayerManager.setVideoSurfaceView(surfaceView)
        onDispose {
            PlayerManager.clearVideoSurfaceView(surfaceView)
            previewer.release()
        }
    }

    DisposableEffect(Unit) {
        host?.keepScreenOn(true)
        host?.setImmersive(true)
        if (settings.rememberBrightness && settings.lastBrightness > 0f) {
            host?.setBrightness(settings.lastBrightness)
        }
        onDispose {
            host?.keepScreenOn(false)
            host?.setImmersive(false)
            host?.setLandscape(false)
            host?.onUserLeave = null
            if (!leavingForCast && PlayerManager.state.value.isCurrentVideo) PlayerManager.pause()
        }
    }

    LaunchedEffect(state.isPlaying, state.isCurrentVideo) {
        host?.onUserLeave = {
            val current = PlayerManager.state.value
            if (settings.autoPip && current.isPlaying && current.isCurrentVideo) {
                val size = current.videoSize
                host.enterPip(size?.width ?: 16, size?.height ?: 9)
            }
        }
    }

    LaunchedEffect(controlsVisible, locked, state.isPlaying, lastInteraction, hasTouch) {
        if (controlsVisible && state.isPlaying && hasTouch) {
            delay(4000)
            controlsVisible = false
        }
    }

    LaunchedEffect(scrubbing, scrubPosition, currentEntry.uriString) {
        if (!scrubbing) {
            previewBitmap = null
            return@LaunchedEffect
        }
        delay(70)
        previewBitmap = if (currentEntry.source == MediaSource.LOCAL) {
            previewer.frame(currentEntry.uri, scrubPosition)
        } else {
            null
        }
    }

    val stepMs = settings.seekStepSec * 1000L

    fun seekByStep(direction: Int) {
        PlayerManager.seekBy(direction * stepMs)
        lastInteraction = System.currentTimeMillis()
    }

    val unsupportedVideoTrack = remember(state.tracks) {
        state.tracks.containsType(C.TRACK_TYPE_VIDEO) &&
            state.tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && !it.isSupported }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val visibleBefore = controlsVisible
                controlsVisible = true
                lastInteraction = System.currentTimeMillis()
                when (event.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.Spacebar -> {
                        PlayerManager.togglePlayPause()
                        true
                    }

                    Key.MediaFastForward -> {
                        seekByStep(1)
                        true
                    }

                    Key.MediaRewind -> {
                        seekByStep(-1)
                        true
                    }

                    Key.MediaNext -> {
                        PlayerManager.next()
                        true
                    }

                    Key.MediaPrevious -> {
                        PlayerManager.previous()
                        true
                    }

                    Key.DirectionRight -> if (!visibleBefore) {
                        seekByStep(1)
                        true
                    } else {
                        false
                    }

                    Key.DirectionLeft -> if (!visibleBefore) {
                        seekByStep(-1)
                        true
                    } else {
                        false
                    }

                    else -> false
                }
            }
            .pointerInput(locked, hasTouch) {
                if (!hasTouch) return@pointerInput
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                        lastInteraction = System.currentTimeMillis()
                    },
                    onDoubleTap = { offset ->
                        if (locked || !settings.doubleTapSeek) return@detectTapGestures
                        val third = size.width / 3f
                        when {
                            offset.x < third -> seekByStep(-1)
                            offset.x > third * 2 -> seekByStep(1)
                            else -> PlayerManager.togglePlayPause()
                        }
                        lastInteraction = System.currentTimeMillis()
                    },
                )
            }
            .pointerInput(locked, hasTouch, settings.gesturesEnabled) {
                if (!hasTouch || locked || !settings.gesturesEnabled) return@pointerInput
                var mode = 0
                var accX = 0f
                var accY = 0f
                var startX = 0f
                var startPosition = 0L
                var startVolume = 0
                var startBrightness = 0.5f
                var target = 0L
                detectDragGestures(
                    onDragStart = { offset ->
                        mode = 0
                        accX = 0f
                        accY = 0f
                        startX = offset.x
                        startPosition = PlayerManager.state.value.positionMs
                        startVolume = runCatching {
                            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        }.getOrDefault(0)
                        startBrightness = host?.brightness() ?: 0.5f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        accX += dragAmount.x
                        accY += dragAmount.y
                        if (mode == 0 && (abs(accX) > 24f || abs(accY) > 24f)) {
                            mode = when {
                                abs(accX) > abs(accY) -> 1
                                startX < size.width / 2f -> 2
                                else -> 3
                            }
                        }
                        when (mode) {
                            1 -> {
                                val duration = PlayerManager.state.value.durationMs
                                val span = max(duration, 60_000L)
                                target = (startPosition + ((accX / size.width) * span).toLong())
                                    .coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
                                indicator = GestureIndicator(
                                    1,
                                    target,
                                    duration,
                                    if (duration > 0) target.toFloat() / duration else 0f,
                                )
                            }

                            2 -> {
                                val value = (startBrightness - accY / size.height).coerceIn(0.02f, 1f)
                                host?.setBrightness(value)
                                indicator = GestureIndicator(2, 0L, 0L, value)
                            }

                            3 -> {
                                val volume = (startVolume - (accY / size.height) * maxVolume)
                                    .roundToInt()
                                    .coerceIn(0, maxVolume)
                                runCatching {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
                                }
                                indicator = GestureIndicator(3, volume.toLong(), maxVolume.toLong(), volume.toFloat() / maxVolume)
                            }
                        }
                    },
                    onDragEnd = {
                        if (mode == 1) {
                            PlayerManager.setSeekExact(true)
                            PlayerManager.seekTo(target)
                            scope.launch {
                                delay(1500)
                                PlayerManager.setSeekExact(false)
                            }
                        }
                        if (mode == 2 && settings.rememberBrightness) {
                            val current = host?.brightness() ?: -1f
                            vm.updateSettings { it.copy(lastBrightness = current) }
                        }
                        indicator = null
                        mode = 0
                    },
                    onDragCancel = {
                        indicator = null
                        mode = 0
                    },
                )
            },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val videoSize = state.videoSize
            val aspect = if (videoSize != null && videoSize.width > 0 && videoSize.height > 0) {
                (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height
            } else {
                16f / 9f
            }
            val containerAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 16f / 9f
            val surfaceModifier = if (aspect > containerAspect) {
                Modifier.fillMaxWidth().aspectRatio(aspect)
            } else {
                Modifier.fillMaxHeight().aspectRatio(aspect)
            }
            AndroidView(
                factory = { surfaceView },
                modifier = surfaceModifier.align(Alignment.Center),
            )
        }

        if (settings.subtitleEnabled && !inPip) {
            SubtitleOverlay(
                cues = state.cues,
                sizeScale = settings.subtitleSizeScale,
                bottomFraction = settings.subtitleBottomFraction,
                background = settings.subtitleBackground,
                isTv = isTv,
            )
        }

        if (state.playbackState == Player.STATE_BUFFERING) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center).size(48.dp),
                color = Color.White,
            )
        }

        indicator?.let { ind ->
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = Color(0xB3000000),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (ind.kind) {
                        1 -> Text(
                            text = "${formatDuration(ind.value)} / ${formatDuration(ind.max)}",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                        )

                        2 -> {
                            Icon(Icons.Default.Brightness6, null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("${(ind.fraction * 100).roundToInt()}%", color = Color.White)
                        }

                        else -> {
                            Icon(Icons.Default.VolumeUp, null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("${ind.value} / ${ind.max}", color = Color.White)
                        }
                    }
                }
            }
        }

        state.error?.let { message ->
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                color = Color(0xE6000000),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(message, color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            PlayerManager.clearError()
                            PlayerManager.play(request.entries, request.index, 0L, true)
                        }) { Text("إعادة المحاولة") }
                        if (MediaActions.canOpenWithOtherApp(context, currentEntry)) {
                            Button(onClick = { MediaActions.openWithOtherApp(context, currentEntry) }) {
                                Text("فتح بتطبيق آخر")
                            }
                        }
                    }
                }
            }
        }

        if (unsupportedVideoTrack) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp),
                color = Color(0xCCB3261E),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = "ترميز الفيديو غير مدعوم على هذا الجهاز",
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        resumeChoice?.let { savedPosition ->
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = Color(0xE6000000),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("متابعة المشاهدة؟", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "توقفت عند ${formatDuration(savedPosition)}",
                        color = Color(0xFFB0BEC5),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            resumeChoice = null
                            PlayerManager.seekTo(savedPosition)
                            PlayerManager.playNow()
                        }) { Text("متابعة") }
                        TextButton(onClick = {
                            resumeChoice = null
                            PlayerManager.seekTo(0L)
                            PlayerManager.playNow()
                        }) { Text("من البداية", color = Color.White) }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !inPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (locked) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    Surface(
                        color = Color(0x99000000),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.padding(bottom = 32.dp),
                    ) {
                        IconButton(onClick = { locked = false }) {
                            Icon(Icons.Default.LockOpen, contentDescription = "إلغاء القفل", tint = Color.White)
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Color(0x99000000))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = currentEntry.title,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = if (isTv) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                            )
                            if (state.queue.size > 1) {
                                Text(
                                    text = "${state.currentIndex + 1} / ${state.queue.size}",
                                    color = Color(0xFFB0BEC5),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        IconButton(onClick = { locked = true; controlsVisible = true }) {
                            Icon(Icons.Default.Lock, contentDescription = "قفل الشاشة", tint = Color.White)
                        }
                        if (castAvailable) {
                            IconButton(onClick = {
                                leavingForCast = true
                                onOpenCast()
                            }) {
                                Icon(Icons.Default.Cast, contentDescription = "إرسال", tint = Color.White)
                            }
                        }
                        if (host?.pipSupported == true && !isTv) {
                            IconButton(onClick = {
                                val size = state.videoSize
                                host.enterPip(size?.width ?: 16, size?.height ?: 9)
                            }) {
                                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "نافذة عائمة", tint = Color.White)
                            }
                        }
                        IconButton(onClick = { showInfo = true }) {
                            Icon(Icons.Default.Info, contentDescription = "معلومات", tint = Color.White)
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Color(0x99000000))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = formatDuration(if (scrubbing) scrubPosition else state.positionMs),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(56.dp),
                            )
                            Box(Modifier.weight(1f)) {
                                Slider(
                                    value = if (scrubbing) {
                                        scrubPosition.toFloat()
                                    } else {
                                        state.positionMs.coerceAtMost(state.durationMs.coerceAtLeast(1L)).toFloat()
                                    },
                                    onValueChange = { value ->
                                        if (!scrubbing) {
                                            scrubbing = true
                                            PlayerManager.setSeekExact(false)
                                        }
                                        scrubPosition = value.toLong()
                                        PlayerManager.seekTo(scrubPosition)
                                        lastInteraction = System.currentTimeMillis()
                                    },
                                    onValueChangeFinished = {
                                        PlayerManager.setSeekExact(true)
                                        PlayerManager.seekTo(scrubPosition)
                                        scrubbing = false
                                        scope.launch {
                                            delay(1500)
                                            PlayerManager.setSeekExact(false)
                                        }
                                    },
                                    valueRange = 0f..(state.durationMs.coerceAtLeast(1L)).toFloat(),
                                )
                                if (scrubbing) {
                                    Surface(
                                        color = Color(0xE6000000),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 44.dp),
                                    ) {
                                        Column(
                                            Modifier.padding(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            previewBitmap?.let { bitmap ->
                                                Image(
                                                    bitmap = bitmap.asImageBitmap(),
                                                    contentDescription = null,
                                                    modifier = Modifier
                                                        .size(width = 168.dp, height = 94.dp)
                                                        .clip(RoundedCornerShape(6.dp)),
                                                )
                                            }
                                            Text(
                                                text = formatDuration(scrubPosition),
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = formatDuration(state.durationMs),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(56.dp),
                                textAlign = TextAlign.End,
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { showSpeed = true }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Speed, contentDescription = "السرعة", tint = Color.White)
                                    Text(
                                        text = formatSpeed(state.speed),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            IconButton(onClick = { PlayerManager.previous() }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "السابق", tint = Color.White)
                            }
                            IconButton(onClick = { seekByStep(-1) }) {
                                Icon(Icons.Default.FastRewind, contentDescription = "تأخير", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    PlayerManager.togglePlayPause()
                                    lastInteraction = System.currentTimeMillis()
                                },
                                modifier = Modifier.size(if (isTv) 72.dp else 56.dp),
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (state.isPlaying) "إيقاف مؤقت" else "تشغيل",
                                    tint = Color.White,
                                    modifier = Modifier.size(if (isTv) 48.dp else 36.dp),
                                )
                            }
                            IconButton(onClick = { seekByStep(1) }) {
                                Icon(Icons.Default.FastForward, contentDescription = "تقديم", tint = Color.White)
                            }
                            IconButton(onClick = { PlayerManager.next() }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "التالي", tint = Color.White)
                            }
                            IconButton(onClick = { showTracks = true }) {
                                Icon(Icons.Default.ClosedCaption, contentDescription = "المسارات", tint = Color.White)
                            }
                            IconButton(onClick = {
                                fullscreen = !fullscreen
                                host?.setLandscape(fullscreen)
                            }) {
                                Icon(
                                    imageVector = if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = "ملء الشاشة",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeed) {
        ModalBottomSheet(onDismissRequest = { showSpeed = false }) {
            Column(Modifier.padding(16.dp)) {
                Text("سرعة التشغيل", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                SPEEDS.forEach { speed ->
                    ListItem(
                        headlineContent = { Text(formatSpeed(speed)) },
                        trailingContent = {
                            if (abs(state.speed - speed) < 0.01f) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                            }
                        },
                        modifier = Modifier.clickable {
                            PlayerManager.setSpeed(speed)
                            showSpeed = false
                        },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showTracks) {
        TracksSheet(
            state = state,
            subtitleCandidates = subtitleCandidates,
            settings = settings,
            message = subtitleMessage,
            onDismiss = { showTracks = false },
            onSelectTrack = { type, group, track -> PlayerManager.selectTrack(type, group, track) },
            onDisableType = { type -> PlayerManager.disableTrackType(type) },
            onLoadSubtitle = { uri, name, mime, language -> loadSubtitle(uri, name, mime, language) },
            onUpdateSettings = { transform -> vm.updateSettings(transform) },
        )
    }

    if (showInfo) {
        VideoInfoSheet(entry = currentEntry, state = state, onDismiss = { showInfo = false })
    }
}

internal fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf("_display_name"), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Throwable) {
        null
    }
}

@Composable
fun SubtitleOverlay(
    cues: List<Cue>,
    sizeScale: Float,
    bottomFraction: Float,
    background: Boolean,
    isTv: Boolean,
) {
    if (cues.isEmpty()) return
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val bottomDp = configuration.screenHeightDp.dp * bottomFraction.coerceIn(0f, 0.6f)
    val fontSize = (if (isTv) 30f else 19f) * sizeScale.coerceIn(0.5f, 3f)
    Box(
        Modifier
            .fillMaxSize()
            .padding(bottom = bottomDp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            cues.forEach { cue ->
                val text = cue.text
                val bitmap = cue.bitmap
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                } else if (!text.isNullOrBlank()) {
                    Text(
                        text = text.toString(),
                        color = Color.White,
                        fontSize = fontSize.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(vertical = 2.dp, horizontal = 12.dp)
                            .then(
                                if (background) {
                                    Modifier
                                        .background(Color(0x99000000), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TracksSheet(
    state: PlayerUiState,
    subtitleCandidates: List<SubtitleHelper.Candidate>,
    settings: AppSettings,
    message: String?,
    onDismiss: () -> Unit,
    onSelectTrack: (Int, Int, Int) -> Unit,
    onDisableType: (Int) -> Unit,
    onLoadSubtitle: (Uri, String, String?, String?) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val documentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = queryDisplayName(context, uri) ?: "subtitle.srt"
            onLoadSubtitle(uri, name, SubtitleFormats.mimeFor(name), null)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text("المسارات", style = MaterialTheme.typography.titleMedium)
            if (message != null) {
                Spacer(Modifier.height(6.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            val audioGroups = state.tracks.groups.withIndex().filter { it.value.type == C.TRACK_TYPE_AUDIO }
            Spacer(Modifier.height(12.dp))
            Text("الصوت", style = MaterialTheme.typography.titleSmall)
            if (audioGroups.isEmpty()) {
                Text("لا توجد مسارات صوتية", style = MaterialTheme.typography.bodySmall)
            }
            audioGroups.forEach { indexed ->
                val group = indexed.value
                for (trackIndex in 0 until group.length) {
                    val format = group.getTrackFormat(trackIndex)
                    ListItem(
                        headlineContent = { Text(trackTitle(format, "صوت")) },
                        supportingContent = { Text(formatDetails(format)) },
                        trailingContent = {
                            if (group.isTrackSelected(trackIndex)) {
                                Text("مُختار", style = MaterialTheme.typography.labelMedium)
                            }
                        },
                        modifier = Modifier.clickable {
                            if (group.isTrackSupported(trackIndex)) {
                                onSelectTrack(C.TRACK_TYPE_AUDIO, indexed.index, trackIndex)
                            }
                        },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text("الترجمة", style = MaterialTheme.typography.titleSmall)
            val textGroups = state.tracks.groups.withIndex().filter { it.value.type == C.TRACK_TYPE_TEXT }
            if (textGroups.isEmpty()) {
                Text("لا توجد ترجمة مضمّنة", style = MaterialTheme.typography.bodySmall)
            }
            textGroups.forEach { indexed ->
                val group = indexed.value
                for (trackIndex in 0 until group.length) {
                    val format = group.getTrackFormat(trackIndex)
                    ListItem(
                        headlineContent = { Text(trackTitle(format, "ترجمة")) },
                        supportingContent = { Text(formatDetails(format)) },
                        trailingContent = {
                            if (group.isTrackSelected(trackIndex)) {
                                Text("مُختار", style = MaterialTheme.typography.labelMedium)
                            }
                        },
                        modifier = Modifier.clickable {
                            if (group.isTrackSupported(trackIndex)) {
                                onSelectTrack(C.TRACK_TYPE_TEXT, indexed.index, trackIndex)
                            }
                        },
                    )
                }
            }
            ListItem(
                headlineContent = { Text("إيقاف الترجمة") },
                modifier = Modifier.clickable { onDisableType(C.TRACK_TYPE_TEXT) },
            )

            Spacer(Modifier.height(8.dp))
            Text("ملفات ترجمة مقترحة", style = MaterialTheme.typography.titleSmall)
            if (subtitleCandidates.isEmpty()) {
                Text(
                    "لم يُعثر على ملفات ترجمة مرتبطة في المجلد نفسه",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            subtitleCandidates.forEach { candidate ->
                ListItem(
                    headlineContent = { Text(candidate.displayName) },
                    supportingContent = {
                        val formatLabel = SubtitleFormats.labelFor(candidate.displayName).orEmpty()
                        val language = candidate.language?.let { " · ${LanguageNames.display(it)}" }.orEmpty()
                        Text(formatLabel + language)
                    },
                    modifier = Modifier.clickable {
                        onLoadSubtitle(candidate.uri, candidate.displayName, candidate.mimeType, candidate.language)
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { documentLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("اختيار ملف ترجمة…") }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text("مظهر الترجمة", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("تفعيل الترجمة", Modifier.weight(1f))
                Switch(
                    checked = settings.subtitleEnabled,
                    onCheckedChange = { value -> onUpdateSettings { it.copy(subtitleEnabled = value) } },
                )
            }
            Text("حجم النص: ${(settings.subtitleSizeScale * 100).roundToInt()}%")
            Slider(
                value = settings.subtitleSizeScale,
                onValueChange = { value -> onUpdateSettings { it.copy(subtitleSizeScale = value) } },
                valueRange = 0.5f..2.5f,
            )
            Text("الموضع العمودي: ${(settings.subtitleBottomFraction * 100).roundToInt()}%")
            Slider(
                value = settings.subtitleBottomFraction,
                onValueChange = { value -> onUpdateSettings { it.copy(subtitleBottomFraction = value) } },
                valueRange = 0f..0.45f,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("خلفية خلف النص", Modifier.weight(1f))
                Switch(
                    checked = settings.subtitleBackground,
                    onCheckedChange = { value -> onUpdateSettings { it.copy(subtitleBackground = value) } },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

internal fun trackTitle(format: Format, fallback: String): String {
    val label = format.label
    if (!label.isNullOrBlank()) return label
    val language = format.language
    if (!language.isNullOrBlank() && language != "und") return LanguageNames.display(language)
    return fallback
}

internal fun formatDetails(format: Format): String {
    val parts = mutableListOf<String>()
    format.sampleMimeType?.let { parts.add(it.substringAfter('/')) }
    if (format.width > 0 && format.height > 0) parts.add("${format.width}×${format.height}")
    if (format.frameRate > 0f) parts.add("${format.frameRate.roundToInt()} fps")
    if (format.channelCount > 0) parts.add("${format.channelCount} قناة")
    if (format.sampleRate > 0) parts.add("${format.sampleRate / 1000} kHz")
    if (format.bitrate > 0) parts.add(formatBitrate(format.bitrate))
    return parts.joinToString(" · ")
}

@Composable
private fun VideoInfoSheet(
    entry: MediaEntry,
    state: PlayerUiState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            InfoRow("الملف", entry.displayName)
            InfoRow("الصيغة", entry.mimeType ?: "غير معروفة")
            InfoRow("الحجم", formatFileSize(context, entry.size))
            if (entry.width > 0 && entry.height > 0) InfoRow("الأبعاد", formatResolution(entry.width, entry.height))
            if (entry.path != null) InfoRow("المسار", entry.path)
            InfoRow(
                "الدعم",
                when (ContainerSupport.support(entry.mimeType, entry.displayName)) {
                    true -> "مدعوم"
                    false -> "غير مدعوم على هذا الجهاز"
                    null -> "غير معروف — يُتحقق عند التشغيل"
                },
            )
            Spacer(Modifier.height(12.dp))
            Text("المسارات الفعلية", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            if (state.tracks.groups.isEmpty()) {
                Text("لم تُقرأ المسارات بعد", style = MaterialTheme.typography.bodySmall)
            }
            state.tracks.groups.forEach { group ->
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val type = when (group.type) {
                        C.TRACK_TYPE_VIDEO -> "فيديو"
                        C.TRACK_TYPE_AUDIO -> "صوت"
                        C.TRACK_TYPE_TEXT -> "ترجمة"
                        else -> "أخرى"
                    }
                    InfoRow(
                        label = type,
                        value = trackTitle(format, type) + " · " + formatDetails(format) +
                            if (group.isTrackSupported(i)) "" else " · غير مدعوم",
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}