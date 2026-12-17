package com.agon.app.ui.player

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.agon.app.core.formatDateTime
import com.agon.app.core.formatFileSize
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.ui.LocalImageLoader
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.MediaActions
import com.agon.app.ui.PlaybackLauncher
import com.agon.app.ui.components.InfoRow
import com.agon.app.viewmodel.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ImageDetails(
    val width: Int,
    val height: Int,
    val animated: Boolean,
    val exif: List<Pair<String, String>>,
)

@Composable
fun ImageViewerScreen(
    vm: LibraryViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    val favorites by vm.favorites.collectAsState()
    val request = remember { PlaybackLauncher.take() }

    if (request == null || request.kind != MediaKind.IMAGE || request.entries.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("لا توجد صورة للعرض", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBack) { Text("رجوع") }
            }
        }
        return
    }

    val entries = remember { mutableStateListOf<MediaEntry>().apply { addAll(request.entries) } }
    val pagerState = rememberPagerState(initialPage = request.index) { entries.size }
    val currentIndex = pagerState.currentPage.coerceIn(0, (entries.size - 1).coerceAtLeast(0))
    val current = entries.getOrNull(currentIndex)

    var controlsVisible by remember { mutableStateOf(true) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var showInfo by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<ImageDetails?>(null) }
    var pendingDelete by remember { mutableStateOf<MediaEntry?>(null) }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        vm.onDeleteConfirmed(result.resultCode == Activity.RESULT_OK)
        val removed = pendingDelete
        pendingDelete = null
        if (removed != null && result.resultCode == Activity.RESULT_OK) {
            entries.remove(removed)
            if (entries.isEmpty()) onBack()
        }
    }

    LaunchedEffect(current?.uriString) {
        rotation = 0f
        scale = 1f
        details = null
    }

    LaunchedEffect(showInfo, current?.uriString) {
        if (showInfo && current != null) {
            details = readImageDetails(context, current)
        }
    }

    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionRight -> {
                        if (pagerState.currentPage < entries.lastIndex) {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                        true
                    }

                    Key.DirectionLeft -> {
                        if (pagerState.currentPage > 0) {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage - 1)
                            }
                        }
                        true
                    }

                    else -> false
                }
            },
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = scale <= 1.01f,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val entry = entries.getOrNull(page)
            if (entry != null) {
                ZoomableImage(
                    entry = entry,
                    rotation = if (page == currentIndex) rotation else 0f,
                    externalScale = if (page == currentIndex) scale else 1f,
                    onScaleChange = { if (page == currentIndex) scale = it },
                    onTap = { controlsVisible = !controlsVisible },
                )
            }
        }

        if (controlsVisible && current != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color(0x99000000))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = current.title,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "${currentIndex + 1} / ${entries.size}",
                        color = Color(0xFFB0BEC5),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                IconButton(onClick = { vm.toggleFavorite(current) }) {
                    val fav = favorites.contains(current.uriString)
                    Icon(
                        imageVector = if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "المفضلة",
                        tint = if (fav) MaterialTheme.colorScheme.primary else Color.White,
                    )
                }
                IconButton(onClick = { showInfo = true }) {
                    Icon(Icons.Default.Info, contentDescription = "معلومات", tint = Color.White)
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color(0x99000000))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { rotation -= 90f }) {
                    Icon(Icons.Default.RotateLeft, contentDescription = "تدوير لليسار", tint = Color.White)
                }
                IconButton(onClick = { rotation += 90f }) {
                    Icon(Icons.Default.RotateRight, contentDescription = "تدوير لليمين", tint = Color.White)
                }
                IconButton(onClick = { scale = (scale * 1.5f).coerceAtMost(6f) }) {
                    Icon(Icons.Default.ZoomIn, contentDescription = "تكبير", tint = Color.White)
                }
                IconButton(onClick = { scale = (scale / 1.5f).coerceAtLeast(1f) }) {
                    Icon(Icons.Default.ZoomOut, contentDescription = "تصغير", tint = Color.White)
                }
                if (MediaActions.canShare(current)) {
                    IconButton(onClick = { MediaActions.share(context, current) }) {
                        Icon(Icons.Default.Share, contentDescription = "مشاركة", tint = Color.White)
                    }
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "حذف", tint = Color.White)
                }
            }
        }
    }

    if (confirmDelete && current != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف الصورة؟") },
            text = { Text("سيتم حذف «${current.displayName}» نهائيًا من الجهاز.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    pendingDelete = current
                    vm.deleteWithConsent(
                        entry = current,
                        requestPermission = { sender ->
                            deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        },
                        onDone = { success ->
                            if (success) {
                                entries.remove(current)
                                if (entries.isEmpty()) onBack()
                            }
                        },
                    )
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } },
        )
    }

    if (showInfo && current != null) {
        ModalBottomSheet(onDismissRequest = { showInfo = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(current.displayName, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                val info = details
                if (info == null) {
                    CircularProgressIndicator()
                } else {
                    InfoRow("الأبعاد", if (info.width > 0) "${info.width}×${info.height}" else "غير معروفة")
                    InfoRow("الحجم", formatFileSize(context, current.size))
                    InfoRow("الصيغة", current.mimeType ?: "غير معروفة")
                    if (info.animated) InfoRow("الحركة", "صورة متحركة")
                    if (current.path != null) InfoRow("المسار", current.path)
                    InfoRow("تاريخ الإضافة", formatDateTime(context, current.dateAddedSec))
                    InfoRow("تاريخ التعديل", formatDateTime(context, current.dateModifiedSec))
                    if (info.exif.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("بيانات EXIF", style = MaterialTheme.typography.titleSmall)
                        info.exif.forEach { (label, value) -> InfoRow(label, value) }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ZoomableImage(
    entry: MediaEntry,
    rotation: Float,
    externalScale: Float,
    onScaleChange: (Float) -> Unit,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val loader = LocalImageLoader.current
    val request = remember(entry.uriString) { ImageRequest.Builder(context).data(entry.uri).build() }
    val painter = rememberAsyncImagePainter(model = request, imageLoader = loader, contentScale = ContentScale.Fit)
    val state by painter.state.collectAsState()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(externalScale) {
        if (externalScale <= 1f) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(entry.uriString) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, 6f)
                    scale = next
                    onScaleChange(next)
                    offset = if (next > 1f) offset + pan else Offset.Zero
                }
            }
            .pointerInput(entry.uriString) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        val next = if (scale > 1f) 1f else 2.5f
                        scale = next
                        onScaleChange(next)
                        if (next == 1f) offset = Offset.Zero
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            is AsyncImagePainter.State.Success -> Image(
                painter = painter,
                contentDescription = entry.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                        rotationZ = rotation
                    },
            )

            is AsyncImagePainter.State.Error -> Text("تعذّر عرض الصورة", color = Color.White)

            else -> CircularProgressIndicator(color = Color.White)
        }
    }
}

private suspend fun readImageDetails(context: Context, entry: MediaEntry): ImageDetails =
    withContext(Dispatchers.IO) {
        var width = entry.width
        var height = entry.height
        var animated = false
        val exif = mutableListOf<Pair<String, String>>()
        try {
            context.contentResolver.openInputStream(entry.uri)?.use { input ->
                if (width <= 0 || height <= 0) {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeStream(input, null, options)
                    width = options.outWidth
                    height = options.outHeight
                }
            }
        } catch (_: Throwable) {
        }
        try {
            animated = detectAnimated(context, entry.uri)
        } catch (_: Throwable) {
        }
        try {
            context.contentResolver.openInputStream(entry.uri)?.use { input ->
                val interfaceExif = ExifInterface(input)
                val map = listOf(
                    ExifInterface.TAG_MAKE to "الشركة المصنّعة",
                    ExifInterface.TAG_MODEL to "الطراز",
                    ExifInterface.TAG_F_NUMBER to "فتحة العدسة",
                    ExifInterface.TAG_EXPOSURE_TIME to "زمن التعريض",
                    ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY to "ISO",
                    ExifInterface.TAG_FOCAL_LENGTH to "البعد البؤري",
                    ExifInterface.TAG_ORIENTATION to "الاتجاه",
                    ExifInterface.TAG_DATETIME_ORIGINAL to "تاريخ الالتقاط",
                    ExifInterface.TAG_GPS_LATITUDE to "خط العرض",
                    ExifInterface.TAG_GPS_LONGITUDE to "خط الطول",
                )
                map.forEach { (tag, label) ->
                    val value = interfaceExif.getAttribute(tag)
                    if (!value.isNullOrBlank()) exif.add(label to value)
                }
            }
        } catch (_: Throwable) {
        }
        ImageDetails(width, height, animated, exif)
    }

/** Real animation detection: GIF with more than one frame, animated WebP or AVIF sequence. */
private fun detectAnimated(context: Context, uri: Uri): Boolean {
    val buffer = ByteArray(65536)
    val read = context.contentResolver.openInputStream(uri)?.use { it.read(buffer) } ?: return false
    if (read < 12) return false
    val head = String(buffer, 0, minOf(read, 16), Charsets.ISO_8859_1)
    if (head.startsWith("GIF")) return gifFrames(buffer, read) > 1
    if (head.startsWith("RIFF") && head.substring(8, 12) == "WEBP") {
        val body = String(buffer, 12, minOf(read - 12, 8192), Charsets.ISO_8859_1)
        return body.contains("ANIM") || body.contains("ANMF")
    }
    val brand = String(buffer, 8, 4, Charsets.ISO_8859_1)
    return brand == "avis"
}

private fun gifFrames(data: ByteArray, length: Int): Int {
    if (length < 13) return 0
    var position = 13
    val flags = data[10].toInt() and 0xFF
    if (flags and 0x80 != 0) position += 3 * (2 shl (flags and 0x07))
    var frames = 0
    while (position < length) {
        val marker = data[position].toInt() and 0xFF
        when (marker) {
            0x21 -> {
                position++
                while (position < length) {
                    val size = data[position].toInt() and 0xFF
                    position++
                    if (size == 0) break
                    position += size
                }
            }

            0x2C -> {
                frames++
                if (position + 9 >= length) return frames
                val localFlags = data[position + 9].toInt() and 0xFF
                position += 10
                if (localFlags and 0x80 != 0) position += 3 * (2 shl (localFlags and 0x07))
                position++
                while (position < length) {
                    val size = data[position].toInt() and 0xFF
                    position++
                    if (size == 0) break
                    position += size
                }
            }

            0x3B -> return frames
            else -> return frames
        }
    }
    return frames
}