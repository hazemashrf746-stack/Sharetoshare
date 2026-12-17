package com.agon.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaSource
import java.io.File

object MediaActions {

    fun canShare(entry: MediaEntry): Boolean = entry.source == MediaSource.LOCAL

    fun share(context: Context, entry: MediaEntry): Boolean {
        if (!canShare(entry)) return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = entry.mimeType ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, entry.uri)
            clipData = ClipData.newRawUri(entry.title, entry.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(Intent.createChooser(intent, "مشاركة عبر"))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun canOpenWithOtherApp(context: Context, entry: MediaEntry): Boolean {
        if (entry.source != MediaSource.LOCAL) return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(entry.uri, entry.mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return intent.resolveActivity(context.packageManager) != null
    }

    fun openWithOtherApp(context: Context, entry: MediaEntry): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(entry.uri, entry.mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (intent.resolveActivity(context.packageManager) == null) return false
        return try {
            context.startActivity(Intent.createChooser(intent, "فتح بواسطة"))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun openFileWithOtherApp(context: Context, file: File, mimeType: String?): Boolean {
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (intent.resolveActivity(context.packageManager) == null) return false
        return try {
            context.startActivity(Intent.createChooser(intent, "فتح بواسطة"))
            true
        } catch (_: Throwable) {
            false
        }
    }
}