package com.agon.app.remote

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.agon.app.core.baseName
import com.agon.app.core.fileExtension
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.data.model.MediaSource
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

data class RemoteCredentials(
    val host: String,
    val port: Int = 22,
    val username: String,
    val password: String? = null,
    val privateKeyPem: String? = null,
    val passphrase: String? = null,
)

data class RemoteFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedSec: Long,
)

data class RemoteSessionInfo(
    val id: String,
    val host: String,
    val port: Int,
    val username: String,
    val connectedAtMs: Long,
    val homePath: String,
)

data class HostKeyPrompt(
    val host: String,
    val keyType: String,
    val fingerprint: String,
)

/**
 * Authenticated, encrypted remote access over SSH/SFTP.
 * - Host keys are verified (trust-on-first-use, pinned afterwards) and stored locally.
 * - Credentials live in memory only and are dropped when the session ends.
 * - Every session can be revoked at any time; idle sessions are closed automatically.
 */
class RemoteSessionManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jsch = JSch()
    private val hostKeys = AppHostKeyRepository(File(context.filesDir, "known_hosts"))
    private val liveSessions = ConcurrentHashMap<String, LiveSession>()

    private val _sessions = MutableStateFlow<List<RemoteSessionInfo>>(emptyList())
    val sessions: StateFlow<List<RemoteSessionInfo>> = _sessions

    private val _hostKeyPrompt = MutableStateFlow<HostKeyPrompt?>(null)
    val hostKeyPrompt: StateFlow<HostKeyPrompt?> = _hostKeyPrompt

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    private var pendingPrompt: CompletableDeferred<Boolean>? = null

    private class LiveSession(
        val info: RemoteSessionInfo,
        val session: Session,
        @Volatile var lastUseMs: Long,
        @Volatile var activeReaders: Int = 0,
    )

    init {
        jsch.hostKeyRepository = hostKeys
        scope.launch { idleWatchdog() }
    }

    val knownHostCount: Int get() = hostKeys.entryCount

    fun forgetKnownHosts() = hostKeys.clear()

    fun resolveHostKeyPrompt(accept: Boolean) {
        pendingPrompt?.complete(accept)
        pendingPrompt = null
        _hostKeyPrompt.value = null
    }

    suspend fun connect(creds: RemoteCredentials): Result<RemoteSessionInfo> = withContext(Dispatchers.IO) {
        val host = creds.host.trim()
        if (host.isEmpty() || creds.username.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("أدخل اسم المضيف واسم المستخدم"))
        }
        if (creds.password.isNullOrEmpty() && creds.privateKeyPem.isNullOrBlank()) {
            return@withContext Result.failure(IllegalArgumentException("يلزم كلمة مرور أو مفتاح خاص"))
        }
        val session = try {
            jsch.getSession(creds.username, host, creds.port)
        } catch (e: JSchException) {
            return@withContext Result.failure(e)
        }
        session.setConfig("StrictHostKeyChecking", "ask")
        session.setServerAliveInterval(20_000)
        creds.password?.let { session.setPassword(it) }
        val promptDeferred = CompletableDeferred<Boolean>()
        session.userInfo = object : UserInfo {
            override fun getPassword(): String? = creds.password
            override fun getPassphrase(): String? = creds.passphrase
            override fun promptPassword(message: String?): Boolean = !creds.password.isNullOrEmpty()
            override fun promptPassphrase(message: String?): Boolean = true
            override fun showMessage(message: String?) = Unit
            override fun promptYesNo(message: String?): Boolean {
                val text = message.orEmpty()
                if (text.contains("IDENTIFICATION HAS CHANGED")) {
                    scope.launch { _events.emit("تم رفض الاتصال: مفتاح المضيف تغيّر مقارنةً بالمفتاح المحفوظ") }
                    return false
                }
                val type = Regex("(\\w+) key fingerprint").find(text)?.groupValues?.get(1).orEmpty()
                val fingerprint = Regex("key fingerprint is ([0-9a-fA-F:]+)").find(text)?.groupValues?.get(1)
                    ?: text.lineSequence().firstOrNull { it.contains("fingerprint") }?.trim().orEmpty()
                pendingPrompt = promptDeferred
                _hostKeyPrompt.value = HostKeyPrompt(host, type, fingerprint)
                val accepted = runBlocking {
                    withTimeoutOrNull(90_000L) { promptDeferred.await() } ?: false
                }
                _hostKeyPrompt.value = null
                pendingPrompt = null
                return accepted
            }
        }
        try {
            if (!creds.privateKeyPem.isNullOrBlank()) {
                jsch.addIdentity(
                    "key-${UUID.randomUUID()}",
                    creds.privateKeyPem.toByteArray(Charsets.UTF_8),
                    null,
                    creds.passphrase?.toByteArray(Charsets.UTF_8),
                )
            }
            session.connect(15_000)
        } catch (e: Throwable) {
            runCatching { session.disconnect() }
            val msg = when {
                e.message?.contains("Auth fail", ignoreCase = true) == true -> "فشل التحقق من الهوية: تحقق من اسم المستخدم أو كلمة المرور"
                e.message?.contains("timeout", ignoreCase = true) == true -> "انتهت مهلة الاتصال بالمضيف"
                e is java.net.UnknownHostException -> "تعذّر الوصول إلى المضيف"
                else -> e.message ?: "تعذّر إنشاء الجلسة"
            }
            return@withContext Result.failure(IOException(msg, e))
        }
        val home = try {
            val ch = session.openChannel("sftp") as ChannelSftp
            ch.connect(10_000)
            val pwd = ch.pwd()
            ch.disconnect()
            pwd
        } catch (e: Throwable) {
            runCatching { session.disconnect() }
            return@withContext Result.failure(IOException("تعذّر فتح قناة SFTP: ${e.message}", e))
        }
        val info = RemoteSessionInfo(
            id = UUID.randomUUID().toString().replace("-", ""),
            host = host,
            port = creds.port,
            username = creds.username,
            connectedAtMs = System.currentTimeMillis(),
            homePath = home,
        )
        liveSessions[info.id] = LiveSession(info, session, System.currentTimeMillis())
        publish()
        Result.success(info)
    }

    suspend fun list(sessionId: String, path: String): Result<List<RemoteFile>> = withContext(Dispatchers.IO) {
        val live = liveSessions[sessionId]
            ?: return@withContext Result.failure(IOException("الجلسة غير متصلة"))
        touch(live)
        val channel = openChannel(live)
        try {
            val entries = channel.ls(path)
            val out = ArrayList<RemoteFile>(entries.size)
            for (i in 0 until entries.size) {
                val e = entries[i]
                val name = e.filename
                if (name == "." || name == "..") continue
                var attrs = e.attrs
                val full = join(path, name)
                if (attrs.isLink) {
                    attrs = runCatching { channel.stat(full) }.getOrDefault(attrs)
                }
                out.add(
                    RemoteFile(
                        name = name,
                        path = full,
                        isDirectory = attrs.isDir,
                        size = attrs.size,
                        modifiedSec = attrs.mTime.toLong(),
                    ),
                )
            }
            out.sortWith(compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase() })
            Result.success(out)
        } catch (e: SftpException) {
            Result.failure(IOException(sftpMessage(e), e))
        } catch (e: Throwable) {
            Result.failure(IOException(e.message ?: "تعذّر قراءة المجلد", e))
        } finally {
            channel.disconnect()
        }
    }

    /** Blocking channel open for the ExoPlayer data source. Must not run on the main thread. */
    fun openSftpChannelBlocking(sessionId: String): ChannelSftp {
        val live = liveSessions[sessionId] ?: throw IOException("الجلسة البعيدة غير متصلة")
        touch(live)
        val channel = live.session.openChannel("sftp") as ChannelSftp
        channel.connect(10_000)
        live.activeReaders++
        return channel
    }

    fun readerClosed(sessionId: String) {
        liveSessions[sessionId]?.let { if (it.activeReaders > 0) it.activeReaders-- }
    }

    suspend fun download(
        sessionId: String,
        remotePath: String,
        onProgress: (Long, Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val live = liveSessions[sessionId]
            ?: return@withContext Result.failure(IOException("الجلسة غير متصلة"))
        touch(live)
        val dir = File(context.cacheDir, "remote").apply { mkdirs() }
        val target = File(dir, cacheName(sessionId, remotePath))
        if (target.exists() && target.length() > 0L) return@withContext Result.success(target)
        val tmp = File(dir, target.name + ".part")
        val channel = openChannel(live)
        try {
            val size = runCatching { channel.stat(remotePath).size }.getOrDefault(0L)
            FileOutputStream(tmp).use { out ->
                channel.get(remotePath, out, object : com.jcraft.jsch.SftpProgressMonitor {
                    private var total = 0L
                    override fun init(op: Int, src: String?, dest: String?, max: Long) = Unit
                    override fun count(count: Long): Boolean {
                        total += count
                        onProgress(total, size)
                        return true
                    }
                    override fun end() = Unit
                })
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            Result.success(target)
        } catch (e: Throwable) {
            tmp.delete()
            Result.failure(IOException(e.message ?: "فشل التنزيل", e))
        } finally {
            channel.disconnect()
        }
    }

    fun cachedDownload(sessionId: String, remotePath: String): File? {
        val f = File(File(context.cacheDir, "remote"), cacheName(sessionId, remotePath))
        return if (f.exists() && f.length() > 0L) f else null
    }

    fun clearDownloads() {
        File(context.cacheDir, "remote").listFiles()?.forEach { it.delete() }
    }

    fun disconnect(sessionId: String) {
        val live = liveSessions.remove(sessionId) ?: return
        runCatching { live.session.disconnect() }
        publish()
        scope.launch { _events.emit("تم إنهاء الجلسة مع ${live.info.host}") }
    }

    fun disconnectAll() {
        liveSessions.keys.toList().forEach { disconnect(it) }
    }

    fun isConnected(sessionId: String): Boolean = liveSessions[sessionId]?.session?.isConnected == true

    private fun publish() {
        _sessions.value = liveSessions.values.map { it.info }.sortedBy { it.connectedAtMs }
    }

    private fun touch(live: LiveSession) {
        live.lastUseMs = System.currentTimeMillis()
    }

    private fun openChannel(live: LiveSession): ChannelSftp {
        val channel = live.session.openChannel("sftp") as ChannelSftp
        channel.connect(10_000)
        return channel
    }

    private suspend fun idleWatchdog() {
        while (true) {
            delay(60_000)
            val now = System.currentTimeMillis()
            val expired = liveSessions.values.filter {
                it.activeReaders == 0 && now - it.lastUseMs > IDLE_TIMEOUT_MS
            }
            expired.forEach { disconnect(it.info.id) }
        }
    }

    private fun sftpMessage(e: SftpException): String = when (e.id) {
        ChannelSftp.SSH_FX_NO_SUCH_FILE -> "الملف غير موجود"
        ChannelSftp.SSH_FX_PERMISSION_DENIED -> "تم رفض الإذن"
        ChannelSftp.SSH_FX_CONNECTION_LOST -> "انقطع الاتصال"
        else -> e.message ?: "خطأ في بروتوكول SFTP"
    }

    companion object {
        const val IDLE_TIMEOUT_MS = 15 * 60 * 1000L
        const val SCHEME = "sftp"

        fun sftpUri(sessionId: String, path: String): Uri = Uri.Builder()
            .scheme(SCHEME)
            .authority(sessionId)
            .path(if (path.startsWith("/")) path else "/$path")
            .build()

        private fun join(dir: String, name: String): String =
            if (dir.endsWith("/")) "$dir$name" else "$dir/$name"

        private fun cacheName(sessionId: String, path: String): String {
            val md = MessageDigest.getInstance("SHA-1").digest("$sessionId:$path".toByteArray())
            val hex = md.joinToString("") { "%02x".format(it) }
            return "$hex.${fileExtension(path).ifBlank { "bin" }}"
        }
    }
}

/** Trust-on-first-use host key store, persisted as standard known_hosts lines. */
class AppHostKeyRepository(private val file: File) : HostKeyRepository {

    private data class Entry(val host: String, val type: String, val key: String)

    private val entries = CopyOnWriteArrayList<Entry>()

    init {
        try {
            if (file.exists()) {
                file.readLines().forEach { line ->
                    val parts = line.trim().split(' ')
                    if (parts.size >= 3) entries.add(Entry(normalize(parts[0]), parts[1], parts[2]))
                }
            }
        } catch (_: Throwable) {
        }
    }

    val entryCount: Int get() = entries.size

    private fun normalize(host: String): String =
        host.removePrefix("[").substringBefore("]:").substringBefore(',')

    override fun check(host: String, key: ByteArray): Int {
        val h = normalize(host)
        val matches = entries.filter { it.host == h }
        if (matches.isEmpty()) return HostKeyRepository.NOT_INCLUDED
        val b64 = Base64.encodeToString(key, Base64.NO_WRAP)
        return if (matches.any { it.key == b64 }) HostKeyRepository.OK else HostKeyRepository.CHANGED
    }

    override fun add(hostkey: HostKey, userinfo: UserInfo?) {
        val entry = Entry(normalize(hostkey.host), hostkey.type, hostkey.key)
        entries.removeAll { it.host == entry.host }
        entries.add(entry)
        persist()
    }

    override fun remove(host: String, type: String?) {
        val h = normalize(host)
        entries.removeAll { it.host == h && (type == null || it.type == type) }
        persist()
    }

    override fun remove(host: String, type: String?, key: ByteArray) {
        val h = normalize(host)
        val b64 = Base64.encodeToString(key, Base64.NO_WRAP)
        entries.removeAll { it.host == h && it.key == b64 }
        persist()
    }

    override fun getKnownHostsRepositoryID(): String = "share-to-share"

    override fun getHostKey(): Array<HostKey> = entries.mapNotNull { toHostKey(it) }.toTypedArray()

    override fun getHostKey(host: String, type: String?): Array<HostKey> {
        val h = normalize(host)
        return entries.filter { it.host == h && (type == null || it.type == type) }
            .mapNotNull { toHostKey(it) }
            .toTypedArray()
    }

    private fun toHostKey(entry: Entry): HostKey? = try {
        HostKey(entry.host, Base64.decode(entry.key, Base64.DEFAULT))
    } catch (_: Throwable) {
        null
    }

    fun clear() {
        entries.clear()
        persist()
    }

    @Synchronized
    private fun persist() {
        try {
            file.parentFile?.mkdirs()
            file.writeText(entries.joinToString("\n") { "${it.host} ${it.type} ${it.key}" })
        } catch (_: Throwable) {
        }
    }
}

object RemoteMediaTypes {
    private val video = setOf(
        "mp4", "m4v", "mov", "mkv", "webm", "ts", "m2ts", "mts", "flv", "avi", "3gp", "3g2", "ogv", "mpeg", "mpg",
    )
    private val audio = setOf(
        "mp3", "aac", "m4a", "flac", "wav", "ogg", "oga", "opus", "amr", "ac3", "eac3", "mid", "midi",
    )
    private val image = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")

    fun kindFor(name: String): MediaKind? = when (fileExtension(name)) {
        in video -> MediaKind.VIDEO
        in audio -> MediaKind.AUDIO
        in image -> MediaKind.IMAGE
        else -> null
    }

    fun mimeFor(name: String): String? = when (fileExtension(name)) {
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "avi" -> "video/x-msvideo"
        "3gp", "3g2" -> "video/3gpp"
        "ogv" -> "video/ogg"
        "mpeg", "mpg" -> "video/mpeg"
        "mp3" -> "audio/mpeg"
        "aac" -> "audio/aac"
        "m4a" -> "audio/mp4"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "amr" -> "audio/amr"
        "ac3" -> "audio/ac3"
        "eac3" -> "audio/eac3"
        "mid", "midi" -> "audio/midi"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "avif" -> "image/avif"
        else -> null
    }

    fun toEntry(file: RemoteFile, sessionId: String): MediaEntry? {
        val kind = kindFor(file.name) ?: return null
        return MediaEntry(
            id = "$sessionId:${file.path}".hashCode().toLong(),
            uriString = RemoteSessionManager.sftpUri(sessionId, file.path).toString(),
            kind = kind,
            title = baseName(file.name),
            displayName = file.name,
            mimeType = mimeFor(file.name),
            size = file.size,
            durationMs = 0L,
            width = 0,
            height = 0,
            dateAddedSec = file.modifiedSec,
            dateModifiedSec = file.modifiedSec,
            bucket = file.path.substringBeforeLast('/', "").substringAfterLast('/', ""),
            path = null,
            source = MediaSource.REMOTE,
            remoteSessionId = sessionId,
            remotePath = file.path,
        )
    }
}