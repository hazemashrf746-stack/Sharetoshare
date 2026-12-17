package com.agon.app.core

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import java.util.Locale
import kotlin.math.abs

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val total = ms / 1000L
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

fun formatFileSize(context: Context, bytes: Long): String =
    if (bytes <= 0L) "—" else Formatter.formatFileSize(context, bytes)

fun formatRelativeTime(epochSec: Long): String {
    if (epochSec <= 0L) return "—"
    return DateUtils.getRelativeTimeSpanString(
        epochSec * 1000L,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
}

fun formatDateTime(context: Context, epochSec: Long): String {
    if (epochSec <= 0L) return "—"
    return DateUtils.formatDateTime(
        context,
        epochSec * 1000L,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
    )
}

fun formatResolution(width: Int, height: Int): String {
    if (width <= 0 || height <= 0) return "—"
    val short = minOf(width, height)
    val label = when {
        short >= 2160 -> "4K"
        short >= 1440 -> "2K"
        short >= 1080 -> "FHD"
        short >= 720 -> "HD"
        short >= 480 -> "SD"
        else -> null
    }
    return if (label != null) "$label · $width×$height" else "$width×$height"
}

fun formatSpeed(speed: Float): String {
    val text = String.format(Locale.US, "%.2f", speed)
    return text.trimEnd('0').trimEnd('.') + "x"
}

fun formatBitrate(bitsPerSec: Int): String {
    if (bitsPerSec <= 0) return "—"
    return if (bitsPerSec >= 1_000_000) String.format(Locale.US, "%.1f Mbps", bitsPerSec / 1_000_000f)
    else String.format(Locale.US, "%d kbps", bitsPerSec / 1000)
}

fun formatSignedSeconds(deltaMs: Long): String {
    val sec = deltaMs / 1000L
    return if (sec >= 0) "+${formatDuration(abs(sec) * 1000L)}" else "-${formatDuration(abs(sec) * 1000L)}"
}

fun fileExtension(name: String): String {
    val dot = name.lastIndexOf('.')
    return if (dot >= 0 && dot < name.length - 1) name.substring(dot + 1).lowercase(Locale.US) else ""
}

fun baseName(name: String): String {
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) else name
}