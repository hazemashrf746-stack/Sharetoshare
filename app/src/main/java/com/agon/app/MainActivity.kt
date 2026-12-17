package com.agon.app

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.agon.app.core.MediaPermissions
import com.agon.app.core.baseName
import com.agon.app.core.fileExtension
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.data.model.MediaSource
import com.agon.app.player.PlayerManager
import com.agon.app.player.artworkUri
import com.agon.app.ui.LocalAppContainer
import com.agon.app.ui.LocalHasTouch
import com.agon.app.ui.LocalImageLoader
import com.agon.app.ui.LocalIsTv
import com.agon.app.ui.LocalPlayerHost
import com.agon.app.ui.LocalWindowWidthClass
import com.agon.app.ui.PlaybackLauncher
import com.agon.app.ui.PlayerHost
import com.agon.app.ui.WindowWidthClass
import com.agon.app.ui.components.MediaArtwork
import com.agon.app.ui.player.AudioPlayerScreen
import com.agon.app.ui.player.ImageViewerScreen
import com.agon.app.ui.player.VideoPlayerScreen
import com.agon.app.ui.screens.FavoritesScreen
import com.agon.app.ui.screens.HomeScreen
import com.agon.app.ui.screens.ImagesScreen
import com.agon.app.ui.screens.MusicScreen
import com.agon.app.ui.screens.PlaylistDetailScreen
import com.agon.app.ui.screens.PlaylistsScreen
import com.agon.app.ui.screens.RecentScreen
import com.agon.app.ui.screens.RemoteScreen
import com.agon.app.ui.screens.SearchScreen
import com.agon.app.ui.screens.SettingsScreen
import com.agon.app.ui.screens.VideosScreen
import com.agon.app.ui.theme.AgonAppTheme
import com.agon.app.viewmodel.LibraryViewModel
import com.agon.app.viewmodel.RemoteViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private data class TopLevel(val route: String, val label: String, val icon: ImageVector)

private val phoneTabs = listOf(
    TopLevel("home", "الرئيسية", Icons.Default.Home),
    TopLevel("videos", "فيديو", Icons.Default.Movie),
    TopLevel("music", "موسيقى", Icons.Default.MusicNote),
    TopLevel("images", "صور", Icons.Default.Image),
    TopLevel("more", "المزيد", Icons.Default.MoreHoriz),
)

private val sideTabs = listOf(
    TopLevel("home", "الرئيسية", Icons.Default.Home),
    TopLevel("videos", "فيديو", Icons.Default.Movie),
    TopLevel("music", "موسيقى", Icons.Default.MusicNote),
    TopLevel("images", "صور", Icons.Default.Image),
    TopLevel("favorites", "المفضلة", Icons.Default.Star),
    TopLevel("playlists", "القوائم", Icons.Default.PlaylistPlay),
    TopLevel("recent", "السجل", Icons.Default.History),
    TopLevel("remote", "الأجهزة", Icons.Default.Cast),
    TopLevel("search", "بحث", Icons.Default.Search),
    TopLevel("settings", "الإعدادات", Icons.Default.Settings),
)

class MainActivity : ComponentActivity() {

    private lateinit var host: PlayerHost
    private val pendingRoute = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = App.container(this)
        host = PlayerHost(this)
        host.pipSupported = container.capabilities.pictureInPictureSupported
        PlayerManager.connect(this)
        container.cast.initialise()
        handleIntent(intent)
        setContent { ShareToShareRoot(host, pendingRoute) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        host.userLeaveHint()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        host.isInPip = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        val state = PlayerManager.state.value
        val pipJustRequested = System.currentTimeMillis() - host.pipRequestedAt < 2000L
        if (state.isCurrentVideo && state.isPlaying && !host.isInPip && !pipJustRequested) {
            PlayerManager.pause()
        }
    }

    override fun onDestroy() {
        PlayerManager.saveQueueSnapshot()
        if (!PlayerManager.state.value.isPlaying) {
            PlayerManager.release()
        }
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        val action = intent?.action ?: return
        val uris: List<Uri> = when (action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
            )

            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java,
            ) ?: emptyList()

            else -> emptyList()
        }
        if (uris.isEmpty()) return
        val entries = uris.mapNotNull { entryFromUri(it) }
        if (entries.isEmpty()) {
            Toast.makeText(this, "تعذّر فتح الملف", Toast.LENGTH_SHORT).show()
            return
        }
        PlaybackLauncher.request(entries, 0)
        pendingRoute.value = when (entries.first().kind) {
            MediaKind.VIDEO -> "player/video"
            MediaKind.AUDIO -> "player/audio"
            MediaKind.IMAGE -> "player/image"
        }
    }

    private fun entryFromUri(uri: Uri): MediaEntry? {
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
        val name0 = uri.lastPathSegment.orEmpty()
        val kind = when {
            mime?.startsWith("video/") == true -> MediaKind.VIDEO
            mime?.startsWith("audio/") == true -> MediaKind.AUDIO
            mime?.startsWith("image/") == true -> MediaKind.IMAGE
            else -> when (fileExtension(name0)) {
                "mp4", "mkv", "webm", "avi", "mov", "flv", "ts", "m4v", "3gp" -> MediaKind.VIDEO
                "mp3", "m4a", "flac", "wav", "ogg", "opus", "aac" -> MediaKind.AUDIO
                "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic" -> MediaKind.IMAGE
                else -> null
            }
        } ?: return null
        var name = name0.ifBlank { "ملف" }
        var size = 0L
        runCatching {
            contentResolver.query(uri, arrayOf("_display_name", "_size"), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0) ?: name
                    size = c.getLong(1)
                }
            }
        }
        return MediaEntry(
            id = uri.toString().hashCode().toLong(),
            uriString = uri.toString(),
            kind = kind,
            title = baseName(name),
            displayName = name,
            mimeType = mime,
            size = size,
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
}

@Composable
fun ShareToShareRoot(host: PlayerHost, pendingRoute: StateFlow<String?>) {
    val context = LocalContext.current
    val container = App.container(context)
    val libraryVm: LibraryViewModel = viewModel()
    val settings by libraryVm.settings.collectAsState()
    val dark = when (settings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    AgonAppTheme(darkTheme = dark) {
        CompositionLocalProvider(
            LocalAppContainer provides container,
            LocalImageLoader provides container.imageLoader,
            LocalIsTv provides container.capabilities.isTelevision,
            LocalHasTouch provides container.capabilities.hasTouchscreen,
            LocalPlayerHost provides host,
            LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
            AppShell(libraryVm = libraryVm, pendingRoute = pendingRoute)
        }
    }
}

@Composable
private fun AppShell(libraryVm: LibraryViewModel, pendingRoute: StateFlow<String?>) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val remoteVm: RemoteViewModel = viewModel()
    val widthClass = com.agon.app.ui.rememberWindowWidthClass()
    val isTv = LocalIsTv.current
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val isPlayerRoute = route?.startsWith("player/") == true
    val wide = isTv || widthClass != WindowWidthClass.COMPACT

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { libraryVm.refreshPermissions() }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(Unit) {
        libraryVm.refreshPermissions()
        MediaPermissions.notificationPermission()?.let { permission ->
            if (!MediaPermissions.granted(context, permission)) notificationLauncher.launch(permission)
        }
    }

    val queuedRoute by pendingRoute.collectAsState()
    LaunchedEffect(queuedRoute) {
        queuedRoute?.let {
            navController.navigate(it)
            (pendingRoute as MutableStateFlow).value = null
        }
    }

    val openMedia: (List<MediaEntry>, Int) -> Unit = { list, index ->
        PlaybackLauncher.request(list, index)
        val kind = list.getOrNull(index)?.kind
        navController.navigate(
            when (kind) {
                MediaKind.VIDEO -> "player/video"
                MediaKind.AUDIO -> "player/audio"
                MediaKind.IMAGE -> "player/image"
                null -> "home"
            },
        )
    }

    val onTab: (String) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        bottomBar = {
            if (!isPlayerRoute && !wide) {
                Column {
                    MiniPlayer(onOpen = { navController.navigate("player/audio") })
                    NavigationBar {
                        phoneTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = { onTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Row(
            Modifier
                .fillMaxSize()
                .padding(if (isPlayerRoute) PaddingValues(0.dp) else padding),
        ) {
            if (!isPlayerRoute && wide) {
                SideNav(
                    items = sideTabs,
                    current = route,
                    isTv = isTv,
                    onSelect = { onTab(it.route) },
                )
            }
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier.weight(1f),
            ) {
                composable("home") {
                    HomeScreen(
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onNavigate = { navController.navigate(it) },
                        onRequestPermissions = {
                            permissionLauncher.launch(MediaPermissions.required().toTypedArray())
                        },
                    )
                }
                composable("videos") {
                    VideosScreen(
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onSearch = { navController.navigate("search") },
                    )
                }
                composable("music") {
                    MusicScreen(
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onSearch = { navController.navigate("search") },
                    )
                }
                composable("images") {
                    ImagesScreen(
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onSearch = { navController.navigate("search") },
                    )
                }
                composable("more") {
                    MoreScreen(onNavigate = { navController.navigate(it) })
                }
                composable("favorites") {
                    FavoritesScreen(
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("playlists") {
                    PlaylistsScreen(
                        vm = libraryVm,
                        onOpenPlaylist = { navController.navigate("playlist/$it") },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("playlist/{id}") { entry ->
                    PlaylistDetailScreen(
                        playlistId = entry.arguments?.getString("id").orEmpty(),
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("recent") {
                    RecentScreen(
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("remote") {
                    RemoteScreen(
                        vm = remoteVm,
                        libraryVm = libraryVm,
                        onOpenMedia = openMedia,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("settings") {
                    SettingsScreen(vm = libraryVm, onBack = { navController.popBackStack() })
                }
                composable("search") {
                    SearchScreen(
                        vm = libraryVm,
                        onOpenMedia = openMedia,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("player/video") {
                    VideoPlayerScreen(
                        vm = libraryVm,
                        onBack = { navController.popBackStack() },
                        onOpenCast = { navController.navigate("remote") },
                    )
                }
                composable("player/audio") {
                    AudioPlayerScreen(
                        vm = libraryVm,
                        onBack = { navController.popBackStack() },
                        onOpenCast = { navController.navigate("remote") },
                    )
                }
                composable("player/image") {
                    ImageViewerScreen(vm = libraryVm, onBack = { navController.popBackStack() })
                }
            }
        }
    }
}

@Composable
private fun SideNav(
    items: List<TopLevel>,
    current: String?,
    isTv: Boolean,
    onSelect: (TopLevel) -> Unit,
) {
    Surface(
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxHeight()
            .width(if (isTv) 190.dp else 88.dp),
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 6.dp else 2.dp),
        ) {
            items.forEach { item ->
                val selected = current == item.route
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        )
                        .clickable { onSelect(item) }
                        .padding(vertical = if (isTv) 12.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        modifier = Modifier.size(if (isTv) 32.dp else 24.dp),
                        tint = if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = item.label,
                        style = if (isTv) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreScreen(onNavigate: (String) -> Unit) {
    val entries = listOf(
        Triple("المفضلة", Icons.Default.Star, "favorites"),
        Triple("قوائم التشغيل", Icons.Default.PlaylistPlay, "playlists"),
        Triple("السجل", Icons.Default.History, "recent"),
        Triple("الأجهزة والإرسال", Icons.Default.Cast, "remote"),
        Triple("بحث", Icons.Default.Search, "search"),
        Triple("الإعدادات", Icons.Default.Settings, "settings"),
    )
    Column(Modifier.fillMaxSize()) {
        Text(
            text = "المزيد",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(16.dp),
        )
        entries.forEach { (label, icon, target) ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    Modifier
                        .clickable { onNavigate(target) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null)
                    Spacer(Modifier.width(16.dp))
                    Text(label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun MiniPlayer(onOpen: () -> Unit) {
    val state by PlayerManager.state.collectAsState()
    val item = state.currentItem ?: return
    if (state.isCurrentVideo) return
    Surface(
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .clickable(onClick = onOpen)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp)),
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
                    fontWeight = FontWeight.Medium,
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
            IconButton(onClick = { PlayerManager.togglePlayPause() }) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (state.isPlaying) "إيقاف مؤقت" else "تشغيل",
                )
            }
            IconButton(onClick = { PlayerManager.next() }) {
                Icon(Icons.Default.SkipNext, contentDescription = "التالي")
            }
        }
    }
}