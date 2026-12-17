package com.agon.app.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.agon.app.core.SubtitleFormats
import com.agon.app.core.baseName
import com.agon.app.core.fileExtension
import com.agon.app.data.model.MediaEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest

/**
 * Finds side-car subtitle files that actually exist next to a video and prepares them for
 * ExoPlayer. Nothing is suggested unless the file can really be opened.
 */
class SubtitleHelper(private val context: Context) {

    data class Candidate(
        val displayName: String,
        val uri: Uri,
        val mimeType: String,
        val language: String?,
        val exactMatch: Boolean,
    )

    suspend fun findRelated(entry: MediaEntry): List<Candidate> = withContext(Dispatchers.IO) {
        val path = entry.path ?: return@withContext emptyList()
        val folder = path.substringBeforeLast('/', "")
        if (folder.isEmpty()) return@withContext emptyList()
        val videoBase = baseName(entry.displayName).lowercase()
        val found = LinkedHashMap<String, Candidate>()

        // 1) Direct file listing when the platform allows it.
        try {
            val dir = File(folder)
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (!file.isFile) return@forEach
                    val ext = fileExtension(file.name)
                    if (ext !in SubtitleFormats.extensions) return@forEach
                    if (!file.canRead()) return@forEach
                    val candidate = build(file.name, Uri.fromFile(file), videoBase) ?: return@forEach
                    found[file.absolutePath] = candidate
                }
            }
        } catch (_: Throwable) {
        }

        // 2) MediaStore.Files query (covers devices where directory listing is restricted).
        try {
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf("_id", "_display_name", "_data", "mime_type")
            val like = SubtitleFormats.extensions.joinToString(" OR ") { "_display_name LIKE ?" }
            val selection = "_data LIKE ? AND ($like)"
            val args = arrayOf("$folder/%") + SubtitleFormats.extensions.map { "%.$it" }
            context.contentResolver.query(collection, projection, selection, args, "_display_name ASC")?.use { c ->
                val idIdx = c.getColumnIndex("_id")
                val nameIdx = c.getColumnIndex("_display_name")
                val dataIdx = c.getColumnIndex("_data")
                while (c.moveToNext()) {
                    val name = if (nameIdx >= 0) c.getString(nameIdx) else null ?: continue
                    val data = if (dataIdx >= 0) c.getString(dataIdx) else null ?: continue
                    if (found.containsKey(data)) continue
                    val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                    val uri = ContentUris.withAppendedId(collection, id)
                    if (!canOpen(uri)) continue
                    build(name, uri, videoBase)?.let { found[data] = it }
                }
            }
        } catch (_: Throwable) {
        }

        found.values.sortedWith(
            compareByDescending<Candidate> { it.exactMatch }.thenBy { it.displayName.lowercase() },
        )
    }

    private fun build(name: String, uri: Uri, videoBase: String): Candidate? {
        val mime = SubtitleFormats.mimeFor(name) ?: return null
        val subtitleBase = baseName(name).lowercase()
        val exact = subtitleBase == videoBase
        val related = exact || subtitleBase.startsWith(videoBase) || videoBase.startsWith(subtitleBase)
        if (!related) return null
        val language = languageOf(name, videoBase)
        return Candidate(name, uri, mime, language, exact)
    }

    private fun languageOf(fileName: String, videoBase: String): String? {
        val base = baseName(fileName).lowercase()
        val suffix = when {
            base.startsWith(videoBase) -> base.removePrefix(videoBase).trim('.', ' ', '_', '-')
            else -> base.substringAfterLast('.', "")
        }
        if (suffix.isBlank()) return null
        return if (Regex("^[a-z]{2,3}(-[a-z]{2,4})?$").matches(suffix)) suffix else null
    }

    private fun canOpen(uri: Uri): Boolean = try {
        context.contentResolver.openInputStream(uri)?.use { true } ?: false
    } catch (_: Throwable) {
        false
    }

    /** Copies the subtitle into the app cache so ExoPlayer can always read it. */
    suspend fun prepare(uri: Uri, displayName: String): Uri? = withContext(Dispatchers.IO) {
        val ext = fileExtension(displayName).ifBlank { "srt" }
        val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
        val target = File(dir, "${sha1(uri.toString())}.$ext")
        if (target.exists() && target.length() > 0L) return@withContext Uri.fromFile(target)
        try {
            val input = openInput(uri) ?: return@withContext null
            input.use { ins ->
                FileOutputStream(target).use { out -> ins.copyTo(out, 64 * 1024) }
            }
            Uri.fromFile(target)
        } catch (_: Throwable) {
            target.delete()
            null
        }
    }

    private fun openInput(uri: Uri): InputStream? {
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return null
                FileInputStream(File(path))
            } else {
                context.contentResolver.openInputStream(uri)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun sha1(value: String): String =
        MessageDigest.getInstance("SHA-1").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    fun clearCache() {
        File(context.cacheDir, "subtitles").listFiles()?.forEach { it.delete() }
    }
}

object LanguageNames {
    private val names = mapOf(
        "ar" to "العربية", "en" to "English", "fr" to "Français", "es" to "Español", "de" to "Deutsch",
        "tr" to "Türkçe", "fa" to "فارسی", "hi" to "हिन्दी", "ur" to "اردو", "zh" to "中文",
        "ja" to "日本語", "ko" to "한국어", "ru" to "Русский", "it" to "Italiano", "pt" to "Português",
        "nl" to "Nederlands", "sv" to "Svenska", "id" to "Indonesia", "ms" to "Melayu", "el" to "Ελληνικά",
        "he" to "עברית", "iw" to "עברית", "th" to "ไทย", "vi" to "Tiếng Việt", "pl" to "Polski",
        "ro" to "Română", "uk" to "Українська", "cs" to "Čeština", "hu" to "Magyar", "da" to "Dansk",
        "fi" to "Suomi", "no" to "Norsk", "bg" to "Български", "sr" to "Српски", "hr" to "Hrvatski",
        "sk" to "Slovenčina", "sl" to "Slovenščina", "ca" to "Català", "bn" to "বাংলা", "ta" to "தமிழ்",
        "te" to "తెలుగు", "ml" to "മലയാളം", "kn" to "ಕನ್ನಡ", "mr" to "मराठी", "pa" to "ਪੰਜਾਬੀ",
        "gu" to "ગુજરાતી", "af" to "Afrikaans", "sw" to "Kiswahili", "und" to "غير محدد",
    )

    fun display(code: String?): String {
        if (code.isNullOrBlank()) return "غير محدد"
        val normalized = code.lowercase().substringBefore('-')
        return names[normalized] ?: code
    }
}