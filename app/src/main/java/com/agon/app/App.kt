package com.agon.app

import android.app.Application
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.disk.DiskCache
import coil3.video.VideoFrameDecoder
import com.agon.app.core.DeviceCapabilities
import com.agon.app.data.AppStore
import com.agon.app.data.LibraryRepository
import com.agon.app.player.SubtitleHelper
import com.agon.app.remote.CastManager
import com.agon.app.remote.DlnaManager
import com.agon.app.remote.LocalMediaServer
import com.agon.app.remote.RemoteSessionManager
import okio.Path.Companion.toOkioPath

class App : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        instance = this
    }

    companion object {
        @Volatile
        var instance: App? = null
            private set

        fun container(context: Context): AppContainer =
            (context.applicationContext as App).container
    }
}

class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
    val store = AppStore(appContext)
    val library = LibraryRepository(appContext)
    val capabilities = DeviceCapabilities(appContext)
    val subtitles = SubtitleHelper(appContext)
    val remote = RemoteSessionManager(appContext)
    val dlna = DlnaManager(appContext)
    val cast = CastManager(appContext)
    val mediaServer = LocalMediaServer(appContext)

    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(appContext)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(appContext, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(appContext.cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(200L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}