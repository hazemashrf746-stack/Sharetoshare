package com.agon.app.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionResult
import com.agon.app.App
import com.agon.app.MainActivity
import com.agon.app.R
import com.agon.app.remote.HybridDataSourceFactory
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Single playback engine for the whole app: audio keeps playing in the background with a
 * media session (notification, lock screen, Bluetooth buttons) and video uses the same
 * session so queue, casting and resume stay consistent.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val container = App.container(applicationContext)
        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this)
                    .setDataSourceFactory(HybridDataSourceFactory(this, container.remote)),
            )
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekParameters(SeekParameters.DEFAULT)
            .build()
        player = exo

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val session = MediaSession.Builder(this, exo)
            .setSessionActivity(openApp)
            .setCallback(callback)
            .build()
        mediaSession = session
        addSession(session)
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_notification) },
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exo = player
        if (exo == null || !exo.playWhenReady || exo.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        super.onDestroy()
    }

    private val callback = object : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = SessionCommands.Builder()
                .addSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.commands)
                .add(SessionCommand(ACTION_SEEK_MODE, Bundle.EMPTY))
                .add(SessionCommand(ACTION_ADD_SUBTITLE, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val exo = player ?: return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_UNKNOWN))
            when (customCommand.customAction) {
                ACTION_SEEK_MODE -> {
                    val exact = args.getBoolean("exact", false)
                    exo.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                ACTION_ADD_SUBTITLE -> {
                    val item = exo.currentMediaItem
                        ?: return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_UNKNOWN))
                    val uri = args.getString("uri")?.let { Uri.parse(it) }
                        ?: return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_UNKNOWN))
                    val config = MediaItem.SubtitleConfiguration.Builder(uri)
                        .setMimeType(args.getString("mime"))
                        .setLanguage(args.getString("language"))
                        .setLabel(args.getString("label"))
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                    val existing = item.localConfiguration?.subtitleConfigurations.orEmpty()
                        .filterNot { it.uri == uri }
                    val updated = item.buildUpon()
                        .setSubtitleConfigurations(existing + config)
                        .build()
                    val index = exo.currentMediaItemIndex
                    val position = exo.currentPosition
                    val playWhenReady = exo.playWhenReady
                    val timeline = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it) }.toMutableList()
                    if (index in timeline.indices) timeline[index] = updated
                    exo.setMediaItems(timeline, index.coerceAtLeast(0), position)
                    exo.playWhenReady = playWhenReady
                    exo.prepare()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
        }
    }

    companion object {
        const val ACTION_SEEK_MODE = "com.agon.app.SEEK_MODE"
        const val ACTION_ADD_SUBTITLE = "com.agon.app.ADD_SUBTITLE"
    }
}