package com.agon.app.remote

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import com.jcraft.jsch.ChannelSftp
import java.io.IOException
import java.io.InputStream

/**
 * Streams a remote file over SFTP with byte-range support so ExoPlayer never needs the whole
 * file in memory and can seek without downloading it first.
 */
class SftpDataSource(private val remote: RemoteSessionManager) : BaseDataSource(true) {

    private var channel: ChannelSftp? = null
    private var input: InputStream? = null
    private var sessionId: String? = null
    private var currentUri: Uri? = null
    private var bytesRemaining: Long = 0L

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        currentUri = uri
        val id = uri.authority ?: throw IOException("رابط بعيد غير صالح")
        val path = uri.path ?: throw IOException("مسار الملف البعيد مفقود")
        val ch = remote.openSftpChannelBlocking(id)
        channel = ch
        sessionId = id
        try {
            val size = ch.stat(path).size
            val start = dataSpec.position
            if (start >= size) {
                throw IOException("موضع القراءة خارج نطاق الملف")
            }
            val stream = if (start > 0L) ch.get(path, null, start) else ch.get(path)
            input = stream
            bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                dataSpec.length
            } else {
                size - start
            }
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (e: IOException) {
            closeQuietly()
            throw e
        } catch (e: Throwable) {
            closeQuietly()
            throw IOException(e.message ?: "تعذّر فتح الملف البعيد", e)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val stream = input ?: throw IOException("الملف البعيد غير مفتوح")
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val read = try {
            stream.read(buffer, offset, toRead)
        } catch (e: Throwable) {
            throw IOException(e.message ?: "انقطع القراءة من الخادم البعيد", e)
        }
        if (read == -1) return C.RESULT_END_OF_INPUT
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        closeQuietly()
        transferEnded()
    }

    private fun closeQuietly() {
        runCatching { input?.close() }
        runCatching { channel?.disconnect() }
        sessionId?.let { remote.readerClosed(it) }
        input = null
        channel = null
        sessionId = null
        bytesRemaining = 0L
    }
}

/** Routes sftp:// URIs to the SFTP reader and everything else to the platform data sources. */
class HybridDataSourceFactory(
    context: Context,
    private val remote: RemoteSessionManager,
) : DataSource.Factory {

    private val default = DefaultDataSource.Factory(context.applicationContext)

    override fun createDataSource(): DataSource {
        val delegate = default.createDataSource()
        return object : DataSource {
            private var active: DataSource? = null

            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                delegate.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                if (dataSpec.uri.scheme == RemoteSessionManager.SCHEME) {
                    val sftp = SftpDataSource(remote)
                    active = sftp
                    return sftp.open(dataSpec)
                }
                active = delegate
                return delegate.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                (active ?: delegate).read(buffer, offset, length)

            override fun getUri(): Uri? = (active ?: delegate).uri

            override fun close() {
                val current = active
                if (current != null && current !== delegate) current.close()
                delegate.close()
                active = null
            }
        }
    }
}