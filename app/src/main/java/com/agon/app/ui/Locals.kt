package com.agon.app.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import coil3.ImageLoader
import com.agon.app.AppContainer

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer غير متوفر") }
val LocalImageLoader = staticCompositionLocalOf<ImageLoader> { error("ImageLoader غير متوفر") }
val LocalIsTv = staticCompositionLocalOf { false }
val LocalHasTouch = staticCompositionLocalOf { true }
val LocalIsRtl = staticCompositionLocalOf { true }

enum class WindowWidthClass { COMPACT, MEDIUM, EXPANDED }

val LocalWindowWidthClass = staticCompositionLocalOf { WindowWidthClass.COMPACT }

@Composable
fun rememberWindowWidthClass(): WindowWidthClass {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return when {
        widthDp < 600 -> WindowWidthClass.COMPACT
        widthDp < 840 -> WindowWidthClass.MEDIUM
        else -> WindowWidthClass.EXPANDED
    }
}

/** Bridges activity-level features (PiP, immersive mode, brightness) into Compose. */
class PlayerHost(val activity: ComponentActivity) {

    var isInPip by mutableStateOf(false)
        internal set

    var pipSupported: Boolean = false

    var pipRequestedAt: Long = 0L
        private set

    var onUserLeave: (() -> Unit)? = null

    fun enterPip(width: Int, height: Int) {
        if (!pipSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val activity: Activity = this.activity
        try {
            val builder = PictureInPictureParams.Builder()
            if (width > 0 && height > 0) {
                val ratio = Rational(width, height)
                if (ratio.numerator > 0 && ratio.denominator > 0) builder.setAspectRatio(ratio)
            }
            pipRequestedAt = System.currentTimeMillis()
            activity.enterPictureInPictureMode(builder.build())
        } catch (_: Throwable) {
        }
    }

    fun userLeaveHint() {
        onUserLeave?.invoke()
    }

    fun setImmersive(enabled: Boolean) {
        try {
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (enabled) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Throwable) {
        }
    }

    fun setLandscape(landscape: Boolean) {
        try {
            activity.requestedOrientation = if (landscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        } catch (_: Throwable) {
        }
    }

    fun keepScreenOn(enabled: Boolean) {
        try {
            if (enabled) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (_: Throwable) {
        }
    }

    fun brightness(): Float {
        val value = activity.window.attributes.screenBrightness
        return if (value >= 0f) value else 0.5f
    }

    fun setBrightness(value: Float) {
        try {
            val params = activity.window.attributes
            params.screenBrightness = value.coerceIn(0.02f, 1f)
            activity.window.attributes = params
        } catch (_: Throwable) {
        }
    }
}

val LocalPlayerHost = staticCompositionLocalOf<PlayerHost?> { null }