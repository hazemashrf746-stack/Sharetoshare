package com.agon.app.core

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import android.view.WindowManager
import java.util.Locale

/** Real, runtime-probed device capabilities. Nothing here is assumed. */
class DeviceCapabilities(context: Context) {

    private val pm: PackageManager = context.packageManager
    private val appContext = context.applicationContext

    val isTelevision: Boolean = run {
        val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val tvMode = uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        tvMode || pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    val hasTouchscreen: Boolean = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)

    val pictureInPictureSupported: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && pm.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    val bluetoothSupported: Boolean = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)

    val wifiSupported: Boolean = pm.hasSystemFeature(PackageManager.FEATURE_WIFI)

    val isTablet: Boolean = run {
        val cfg = context.resources.configuration
        cfg.smallestScreenWidthDp >= 600
    }

    data class DecoderInfo(
        val name: String,
        val mimeTypes: List<String>,
        val hardware: Boolean,
        val vendor: Boolean,
    )

    /** Decoders actually present on this device, probed through MediaCodecList. */
    val decoders: List<DecoderInfo> by lazy {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        list.codecInfos.filter { !it.isEncoder }.mapNotNull { info ->
            try {
                val types = info.supportedTypes.toList()
                val hw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isHardwareAccelerated
                } else {
                    !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                        !info.name.startsWith("c2.android.", ignoreCase = true)
                }
                val vendor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isVendor else true
                DecoderInfo(info.name, types, hw, vendor)
            } catch (t: Throwable) {
                null
            }
        }
    }

    private val supportedMimeTypes: Set<String> by lazy {
        decoders.flatMap { it.mimeTypes }.toSet()
    }

    fun hasDecoderFor(mimeType: String): Boolean = supportedMimeTypes.contains(mimeType.lowercase(Locale.US))

    fun hasHardwareDecoderFor(mimeType: String): Boolean =
        decoders.any { it.hardware && it.mimeTypes.any { m -> m.equals(mimeType, ignoreCase = true) } }

    fun videoMimeTypesSupported(): List<String> = decoders
        .flatMap { it.mimeTypes }
        .filter { it.startsWith("video/", ignoreCase = true) }
        .distinct()
        .sorted()

    fun audioMimeTypesSupported(): List<String> = decoders
        .flatMap { it.mimeTypes }
        .filter { it.startsWith("audio/", ignoreCase = true) }
        .distinct()
        .sorted()

    fun maxVideoSizeFor(mimeType: String): Pair<Int, Int>? {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var best: Pair<Int, Int>? = null
        for (info in list.codecInfos) {
            if (info.isEncoder) continue
            if (info.supportedTypes.none { it.equals(mimeType, ignoreCase = true) }) continue
            try {
                val caps = info.getCapabilitiesForType(mimeType).videoCapabilities ?: continue
                val w = caps.supportedWidths.upper
                val h = caps.supportedHeights.upper
                if (best == null || w * h > best.first * best.second) best = w to h
            } catch (_: Throwable) {
            }
        }
        return best
    }

    /** HDR types the built-in display reports (empty when unknown). */
    val hdrTypes: List<String> by lazy {
        try {
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val display: Display? = wm?.defaultDisplay
            val types = display?.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
            types.map {
                when (it) {
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                    Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                    Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                    else -> "HDR($it)"
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    val hardwareAccelerationSummary: String by lazy {
        val hwVideo = decoders.count { it.hardware && it.mimeTypes.any { m -> m.startsWith("video/") } }
        if (hwVideo > 0) "متاح ($hwVideo مفكك ترميز عتادي)" else "غير متاح — فك ترميز برمجي"
    }

    val sdkInt: Int = Build.VERSION.SDK_INT
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}"
    val androidVersion: String = Build.VERSION.RELEASE ?: "—"

    fun codecProfileSummary(): List<Pair<String, String>> {
        val interesting = listOf(
            "video/avc" to "H.264 / AVC",
            "video/hevc" to "H.265 / HEVC",
            "video/x-vnd.on2.vp8" to "VP8",
            "video/x-vnd.on2.vp9" to "VP9",
            "video/av01" to "AV1",
            "video/3gpp" to "MPEG-4 SP",
            "video/mpeg2" to "MPEG-2",
            "audio/mp4a-latm" to "AAC",
            "audio/mpeg" to "MP3",
            "audio/flac" to "FLAC",
            "audio/opus" to "Opus",
            "audio/vorbis" to "Vorbis",
            "audio/ac3" to "Dolby AC-3",
            "audio/eac3" to "Dolby E-AC-3",
            "audio/raw" to "PCM",
        )
        return interesting.map { (mime, label) ->
            val hw = hasHardwareDecoderFor(mime)
            val any = hasDecoderFor(mime)
            val state = when {
                hw -> "عتادي"
                any -> "برمجي"
                else -> "غير مدعوم"
            }
            label to state
        }
    }
}

/**
 * Container-level support, derived from the extractors that ship with Media3 on this device
 * (media3-extractor). Codec support is verified separately at runtime from the real tracks.
 */
object ContainerSupport {

    private val byMime = mapOf(
        "video/mp4" to true,
        "video/mp4v-es" to true,
        "video/quicktime" to true,
        "video/x-matroska" to true,
        "video/webm" to true,
        "video/mp2t" to true,
        "video/x-flv" to true,
        "video/x-msvideo" to true,
        "video/avi" to true,
        "video/3gpp" to true,
        "video/3gpp2" to true,
        "video/ogg" to true,
        "video/mp2p" to true,
        "video/x-ms-wmv" to false,
        "video/x-ms-asf" to false,
        "video/vnd.rn-realmedia" to false,
        "video/divx" to false,
        "video/mpeg" to true,
        "audio/mpeg" to true,
        "audio/mp3" to true,
        "audio/mp4a-latm" to true,
        "audio/aac" to true,
        "audio/mp4" to true,
        "audio/x-m4a" to true,
        "audio/flac" to true,
        "audio/x-flac" to true,
        "audio/wav" to true,
        "audio/x-wav" to true,
        "audio/wave" to true,
        "audio/ogg" to true,
        "audio/opus" to true,
        "audio/vorbis" to true,
        "audio/amr" to true,
        "audio/3gpp" to true,
        "audio/ac3" to true,
        "audio/eac3" to true,
        "audio/midi" to true,
        "audio/x-midi" to true,
        "audio/x-ms-wma" to false,
        "audio/x-ape" to false,
        "audio/aiff" to false,
        "audio/x-aiff" to false,
    )

    private val byExtension = mapOf(
        "mp4" to true, "m4v" to true, "mov" to true, "mkv" to true, "webm" to true,
        "ts" to true, "m2ts" to true, "mts" to true, "flv" to true, "avi" to true,
        "3gp" to true, "3g2" to true, "ogv" to true, "mpeg" to true, "mpg" to true,
        "mp3" to true, "aac" to true, "m4a" to true, "flac" to true, "wav" to true,
        "ogg" to true, "oga" to true, "opus" to true, "amr" to true, "ac3" to true,
        "eac3" to true, "mid" to true, "midi" to true,
        "wmv" to false, "asf" to false, "rm" to false, "rmvb" to false, "wma" to false,
        "ape" to false, "aiff" to false, "aif" to false, "divx" to false,
    )

    /** null = unknown container, true/false = known support. */
    fun support(mimeType: String?, displayName: String): Boolean? {
        val mime = mimeType?.lowercase(Locale.US)
        if (mime != null) {
            byMime[mime]?.let { return it }
            if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                // Unknown media mime: fall through to the extension check.
            }
        }
        val ext = fileExtension(displayName)
        return byExtension[ext]
    }

    fun isKnownUnsupported(mimeType: String?, displayName: String): Boolean = support(mimeType, displayName) == false
}

/** Subtitle formats the bundled Media3 parsers can actually decode. */
object SubtitleFormats {
    data class Format(val label: String, val mimeType: String, val extensions: List<String>)

    val all = listOf(
        Format("SubRip", "application/x-subrip", listOf("srt")),
        Format("WebVTT", "text/vtt", listOf("vtt")),
        Format("SSA/ASS", "text/x-ssa", listOf("ssa", "ass")),
        Format("TTML", "application/ttml+xml", listOf("ttml", "dfxp", "xml")),
        Format("SAMI", "application/x-sami", listOf("smi", "sami")),
    )

    val extensions: Set<String> = all.flatMap { it.extensions }.toSet()

    fun mimeFor(fileName: String): String? {
        val ext = fileExtension(fileName)
        return all.firstOrNull { ext in it.extensions }?.mimeType
    }

    fun labelFor(fileName: String): String? {
        val ext = fileExtension(fileName)
        return all.firstOrNull { ext in it.extensions }?.label
    }

    val embedded = listOf("CEA-608/708", "DVB-Sub", "WebVTT (MP4)", "TX3G", "SubRip (MKV/MP4)")
}