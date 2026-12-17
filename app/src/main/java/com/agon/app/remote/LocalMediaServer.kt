package com.agon.app.remote

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Minimal, single-file HTTP server used only while a cast/DLNA session is active, so the
 * receiving device can pull the media straight from this phone over the local network.
 * It binds one file, requires a per-session random token, supports Range requests and is
 * stopped as soon as the session ends. Nothing is uploaded anywhere and no public link is
 * created.
 */
class LocalMediaServer(private val context: Context) {

    @Volatile
    private var socket: ServerSocket? = null
    private var thread: Thread? = null
    private val pool = Executors.newCachedThreadPool()

    @Volatile
    private var sourceUri: Uri? = null

    @Volatile
    private var mimeType: String = "application/octet-stream"

    @Volatile
    private var displayName: String = "media"

    @Volatile
    private var token: String = ""

    val isRunning: Boolean get() = socket?.isClosed == false

    @Synchronized
    fun start(uri: Uri, mime: String?, name: String): String? {
        stop()
        val server = try {
            ServerSocket(0)
        } catch (_: IOException) {
            return null
        }
        sourceUri = uri
        mimeType = mime ?: "application/octet-stream"
        displayName = name
        token = UUID.randomUUID().toString().replace("-", "")
        socket = server
        thread = Thread({ acceptLoop(server) }, "local-media-server").apply {
            isDaemon = true
            start()
        }
        val ip = localIpAddress() ?: return null
        return "http://$ip:${server.localPort}/$token/${Uri.encode(name)}"
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        socket = null
        thread = null
        sourceUri = null
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: IOException) {
                break
            }
            pool.execute { runCatching { handle(client) } }
        }
    }

    private fun handle(client: Socket) {
        client.soTimeout = 20_000
        client.use { s ->
            val reader = s.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2 || !parts[0].equals("GET", ignoreCase = true)) {
                writeStatus(s, "405 Method Not Allowed")
                return
            }
            val path = URLDecoder.decode(parts[1], "UTF-8")
            if (!path.startsWith("/$token/")) {
                writeStatus(s, "403 Forbidden")
                return
            }
            var rangeStart = -1L
            var rangeEnd = -1L
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    val value = line.substringAfter(':').trim()
                    val spec = value.removePrefix("bytes=")
                    val from = spec.substringBefore('-')
                    val to = spec.substringAfter('-', "")
                    rangeStart = from.toLongOrNull() ?: 0L
                    rangeEnd = to.toLongOrNull() ?: -1L
                }
            }
            val uri = sourceUri ?: run {
                writeStatus(s, "404 Not Found")
                return
            }
            val pfd = try {
                context.contentResolver.openFileDescriptor(uri, "r")
            } catch (_: Throwable) {
                null
            } ?: run {
                writeStatus(s, "404 Not Found")
                return
            }
            pfd.use { descriptor ->
                val total = descriptor.statSize
                val start = if (rangeStart >= 0) rangeStart.coerceAtMost(total) else 0L
                val end = if (rangeEnd >= 0 && rangeEnd < total) rangeEnd else total - 1
                val length = end - start + 1
                if (length <= 0) {
                    writeStatus(s, "416 Range Not Satisfiable")
                    return
                }
                val out = s.getOutputStream()
                val header = StringBuilder()
                header.append(if (rangeStart >= 0) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                header.append("Content-Type: $mimeType\r\n")
                header.append("Content-Length: $length\r\n")
                header.append("Accept-Ranges: bytes\r\n")
                if (rangeStart >= 0) header.append("Content-Range: bytes $start-$end/$total\r\n")
                header.append("Connection: close\r\n\r\n")
                out.write(header.toString().toByteArray(Charsets.UTF_8))
                val fis = FileInputStream(descriptor.fileDescriptor)
                try {
                    fis.channel.position(start)
                    val buffer = ByteArray(64 * 1024)
                    var remaining = length
                    while (remaining > 0) {
                        val want = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = fis.read(buffer, 0, want)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        remaining -= read
                    }
                } finally {
                    runCatching { fis.close() }
                }
                out.flush()
            }
        }
    }

    private fun writeStatus(s: Socket, status: String) {
        runCatching {
            s.getOutputStream().write("HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        }
    }

    companion object {
        fun localIpAddress(): String? {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                var fallback: String? = null
                while (interfaces.hasMoreElements()) {
                    val nif = interfaces.nextElement()
                    if (!nif.isUp || nif.isLoopback) continue
                    val addrs = nif.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address) {
                            val host = addr.hostAddress ?: continue
                            if (nif.name.startsWith("wlan")) return host
                            if (fallback == null) fallback = host
                        }
                    }
                }
                fallback
            } catch (_: Throwable) {
                null
            }
        }

        fun contentUriForFile(context: Context, file: File): Uri =
            androidx.core.content.FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file,
            )
    }
}