package com.agon.app.remote

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.NotificationOptions
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CastRoute(
    val id: String,
    val name: String,
    val description: String?,
    val connecting: Boolean,
    val selected: Boolean,
)

data class CastStatus(
    val connected: Boolean = false,
    val deviceName: String = "",
    val title: String? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val idle: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float? = null,
    val muted: Boolean = false,
    val error: String? = null,
)

/**
 * Google Cast support using the official SDK and the built-in Default Media Receiver.
 * The whole feature is hidden unless CastContext can actually be created on this device
 * (Play services present, Cast framework initialised).
 */
class CastManager(private val context: Context) {

    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available

    private val _routes = MutableStateFlow<List<CastRoute>>(emptyList())
    val routes: StateFlow<List<CastRoute>> = _routes

    private val _status = MutableStateFlow(CastStatus())
    val status: StateFlow<CastStatus> = _status

    private var castContext: CastContext? = null
    private var mediaRouter: MediaRouter? = null
    private var routerCallback: MediaRouter.Callback? = null
    private var sessionListener: SessionManagerListener<CastSession>? = null
    private var remoteCallback: RemoteMediaClient.Callback? = null
    private var initialised = false

    val selector: androidx.mediarouter.media.MediaRouteSelector?
        get() = runCatching { castContext?.mergedSelector }.getOrNull()

    fun initialise() {
        if (initialised) return
        initialised = true
        try {
            CastContext.getSharedInstance(
                context.applicationContext,
                ContextCompat.getMainExecutor(context),
            ).addOnCompleteListener { task ->
                val ctx = if (task.isSuccessful) task.result else null
                if (ctx == null) {
                    _available.value = false
                } else {
                    attach(ctx)
                }
            }
        } catch (_: Throwable) {
            _available.value = false
        }
    }

    private fun attach(ctx: CastContext) {
        castContext = ctx
        _available.value = true
        val router = MediaRouter.getInstance(context)
        mediaRouter = router
        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
            override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
            override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
        }
        routerCallback = callback
        val routeSelector = selector
        if (routeSelector != null) {
            runCatching {
                router.addCallback(routeSelector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
            }
        }
        val listener = object : SessionManagerListener<CastSession> {
            override fun onSessionStarting(session: CastSession) = Unit
            override fun onSessionStarted(session: CastSession, sessionId: String) = bindSession(session)
            override fun onSessionStartFailed(session: CastSession, error: Int) {
                _status.value = CastStatus(error = "تعذّر بدء جلسة الإرسال (رمز $error)")
            }

            override fun onSessionEnding(session: CastSession) = Unit
            override fun onSessionEnded(session: CastSession, error: Int) {
                unbindSession()
                _status.value = CastStatus()
            }

            override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
            override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = bindSession(session)
            override fun onSessionResumeFailed(session: CastSession, error: Int) {
                _status.value = CastStatus(error = "تعذّر استئناف الجلسة (رمز $error)")
            }

            override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
        }
        sessionListener = listener
        runCatching { ctx.sessionManager.addSessionManagerListener(listener, CastSession::class.java) }
        refreshRoutes()
        runCatching { ctx.sessionManager.currentCastSession }.getOrNull()?.let { bindSession(it) }
    }

    private fun refreshRoutes() {
        val router = mediaRouter ?: return
        val selector = selector ?: return
        _routes.value = runCatching {
            router.routes
                .filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }
                .map { CastRoute(it.id, it.name, it.description, it.isConnecting, it.isSelected) }
        }.getOrDefault(emptyList())
    }

    fun connect(routeId: String): Boolean {
        val router = mediaRouter ?: return false
        val route = router.routes.firstOrNull { it.id == routeId } ?: return false
        return runCatching {
            router.selectRoute(route)
            true
        }.getOrDefault(false)
    }

    fun disconnect() {
        runCatching { castContext?.sessionManager?.endCurrentSession(true) }
    }

    private fun bindSession(session: CastSession) {
        unbindSession()
        val client = session.remoteMediaClient ?: run {
            _status.value = _status.value.copy(connected = true, deviceName = deviceName(session.castDevice))
            return
        }
        val callback = object : RemoteMediaClient.Callback() {
            override fun onStatusUpdated() = updateFromClient(client)
            override fun onMediaError(error: com.google.android.gms.cast.MediaError) {
                _status.value = _status.value.copy(
                    error = error.reason ?: "حدث خطأ في التشغيل على جهاز الإرسال",
                )
            }

            override fun onQueueStatusUpdated() = updateFromClient(client)
            override fun onMetadataUpdated() = updateFromClient(client)
        }
        remoteCallback = callback
        runCatching { client.registerCallback(callback) }
        updateFromClient(client)
    }

    private fun unbindSession() {
        val callback = remoteCallback ?: return
        remoteCallback = null
        runCatching {
            castContext?.sessionManager?.currentCastSession?.remoteMediaClient?.unregisterCallback(callback)
        }
    }

    private fun deviceName(device: CastDevice?): String =
        device?.friendlyName ?: device?.modelName ?: "جهاز Cast"

    private fun updateFromClient(client: RemoteMediaClient) {
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
        val mediaStatus = runCatching { client.mediaStatus }.getOrNull()
        val position = runCatching { client.approximateStreamPosition }.getOrDefault(0L)
        val duration = runCatching { client.streamDuration }.getOrDefault(0L)
        _status.value = CastStatus(
            connected = true,
            deviceName = deviceName(session?.castDevice),
            title = runCatching {
                client.mediaInfo?.metadata?.getString(MediaMetadata.KEY_TITLE)
            }.getOrNull(),
            playing = client.isPlaying,
            buffering = client.isBuffering,
            idle = mediaStatus?.playerState == MediaStatus.PLAYER_STATE_IDLE || mediaStatus == null,
            positionMs = position,
            durationMs = duration,
            volume = runCatching { session?.volume?.toFloat() }.getOrNull(),
            muted = runCatching { session?.isMute == true }.getOrDefault(false),
            error = null,
        )
    }

    private fun client(): RemoteMediaClient? =
        runCatching { castContext?.sessionManager?.currentCastSession?.remoteMediaClient }.getOrNull()

    fun load(url: String, title: String, mimeType: String?, startMs: Long, autoplay: Boolean): Boolean {
        val remote = client() ?: return false
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, title)
        }
        val info = MediaInfo.Builder(url)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(mimeType ?: "video/mp4")
            .setMetadata(metadata)
            .build()
        val request = MediaLoadRequestData.Builder()
            .setMediaInfo(info)
            .setAutoplay(autoplay)
            .setCurrentTime(startMs)
            .build()
        return runCatching {
            remote.load(request)
            true
        }.getOrDefault(false)
    }

    fun play() {
        runCatching { client()?.play() }
    }

    fun pause() {
        runCatching { client()?.pause() }
    }

    fun stop() {
        runCatching { client()?.stop() }
    }

    fun seek(positionMs: Long) {
        runCatching { client()?.seek(positionMs) }
    }

    fun setVolume(volume: Float) {
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull() ?: return
        runCatching { session.volume = volume.toDouble().coerceIn(0.0, 1.0) }
    }

    fun setMuted(muted: Boolean) {
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull() ?: return
        runCatching { session.setMute(muted) }
    }

    fun refresh() {
        client()?.let { updateFromClient(it) }
    }
}

/** Cast configuration: the built-in Default Media Receiver needs no registration. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(DEFAULT_MEDIA_RECEIVER)
        .setCastMediaOptions(
            CastMediaOptions.Builder()
                .setNotificationOptions(
                    NotificationOptions.Builder()
                        .setTargetActivityClassName("com.agon.app.MainActivity")
                        .build(),
                )
                .build(),
        )
        .setStopReceiverApplicationWhenEndingSession(true)
        .setEnableReconnectionService(true)
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null

    companion object {
        const val DEFAULT_MEDIA_RECEIVER = "CC1AD845"
    }
}