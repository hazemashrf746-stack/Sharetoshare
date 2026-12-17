package com.agon.app.remote

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.net.URL

enum class DlnaKind { RENDERER, SERVER }

data class DlnaDevice(
    val udn: String,
    val friendlyName: String,
    val location: String,
    val kind: DlnaKind,
    val avTransportUrl: String?,
    val renderingControlUrl: String?,
    val contentDirectoryUrl: String?,
) {
    val supportsVolume: Boolean get() = renderingControlUrl != null
    val supportsTransport: Boolean get() = avTransportUrl != null
}

data class DlnaNode(
    val id: String,
    val title: String,
    val isContainer: Boolean,
    val url: String?,
    val mimeType: String?,
    val size: Long,
    val durationMs: Long,
    val childCount: Int,
)

data class DlnaTransportState(
    val state: String,
    val positionMs: Long,
    val durationMs: Long,
    val trackUri: String?,
    val volume: Int?,
)

/**
 * Real UPnP/DLNA support: SSDP discovery on the local network, ContentDirectory browsing and
 * AVTransport / RenderingControl remote control. Only devices that actually answer are listed.
 */
class DlnaManager(private val context: Context) {

    private val _devices = MutableStateFlow<List<DlnaDevice>>(emptyList())
    val devices: StateFlow<List<DlnaDevice>> = _devices

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    suspend fun discover(timeoutMs: Long = 5000L): List<DlnaDevice> = withContext(Dispatchers.IO) {
        _scanning.value = true
        _error.value = null
        try {
            val locations = LinkedHashSet<String>()
            locations.addAll(ssdpSearch("urn:schemas-upnp-org:device:MediaRenderer:1", timeoutMs))
            locations.addAll(ssdpSearch("urn:schemas-upnp-org:device:MediaServer:1", timeoutMs))
            val found = locations.mapNotNull { location ->
                runCatching { describe(location) }.getOrNull()
            }
            val merged = (_devices.value + found)
                .distinctBy { it.udn + it.kind }
                .sortedBy { it.friendlyName.lowercase() }
            _devices.value = merged
            if (merged.isEmpty()) _error.value = "لم يتم العثور على أجهزة DLNA على الشبكة المحلية"
            merged
        } catch (t: Throwable) {
            _error.value = t.message ?: "فشل الاكتشاف"
            _devices.value
        } finally {
            _scanning.value = false
        }
    }

    fun clear() {
        _devices.value = emptyList()
    }

    private fun ssdpSearch(st: String, timeoutMs: Long): List<String> {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = runCatching {
            wm?.createMulticastLock("share-to-share-ssdp")?.apply {
                setReferenceCounted(true)
                acquire()
            }
        }.getOrNull()
        val locations = LinkedHashSet<String>()
        try {
            MulticastSocket().use { socket ->
                socket.soTimeout = 1200
                val message = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: 239.255.255.250:1900\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 3\r\n")
                    append("ST: $st\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                val group = InetAddress.getByName("239.255.255.250")
                socket.send(DatagramPacket(message, message.size, group, 1900))
                val buffer = ByteArray(8192)
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    text.lineSequence()
                        .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                        ?.let { locations.add(it) }
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { lock?.release() }
        }
        return locations.toList()
    }

    private fun describe(location: String): DlnaDevice? {
        val xml = httpGet(location) ?: return null
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))
        var friendlyName = ""
        var udn = ""
        var deviceType = ""
        var avTransport: String? = null
        var rendering: String? = null
        var contentDirectory: String? = null
        var inService = false
        var serviceType = ""
        var controlUrl = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "friendlyName" -> if (friendlyName.isEmpty()) friendlyName = parser.nextText()
                    "UDN" -> if (udn.isEmpty()) udn = parser.nextText()
                    "deviceType" -> if (deviceType.isEmpty()) deviceType = parser.nextText()
                    "service" -> {
                        inService = true
                        serviceType = ""
                        controlUrl = ""
                    }
                    "serviceType" -> if (inService) serviceType = parser.nextText()
                    "controlURL" -> if (inService) controlUrl = parser.nextText()
                }
                XmlPullParser.END_TAG -> if (parser.name == "service") {
                    inService = false
                    val resolved = resolveUrl(location, controlUrl)
                    when {
                        serviceType.contains("AVTransport") -> avTransport = resolved
                        serviceType.contains("RenderingControl") -> rendering = resolved
                        serviceType.contains("ContentDirectory") -> contentDirectory = resolved
                    }
                }
            }
            event = parser.next()
        }
        val kind = when {
            deviceType.contains("MediaRenderer") -> DlnaKind.RENDERER
            deviceType.contains("MediaServer") -> DlnaKind.SERVER
            else -> return null
        }
        if (friendlyName.isBlank()) return null
        return DlnaDevice(
            udn = udn.ifBlank { location },
            friendlyName = friendlyName,
            location = location,
            kind = kind,
            avTransportUrl = avTransport,
            renderingControlUrl = rendering,
            contentDirectoryUrl = contentDirectory,
        )
    }

    suspend fun browse(server: DlnaDevice, objectId: String, start: Int = 0, count: Int = 200): Result<List<DlnaNode>> =
        withContext(Dispatchers.IO) {
            val control = server.contentDirectoryUrl
                ?: return@withContext Result.failure(IOException("الجهاز لا يدعم تصفح المحتوى"))
            try {
                val body = "<ObjectID>${escape(objectId)}</ObjectID>" +
                    "<BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>" +
                    "<StartingIndex>$start</StartingIndex><RequestedCount>$count</RequestedCount>" +
                    "<SortCriteria></SortCriteria>"
                val response = soap(control, SERVICE_CONTENT_DIRECTORY, "Browse", body)
                val didl = extractTag(response, "Result").orEmpty()
                Result.success(parseDidl(didl))
            } catch (e: Throwable) {
                Result.failure(IOException(e.message ?: "تعذّر تصفح محتوى الجهاز", e))
            }
        }

    suspend fun setUri(renderer: DlnaDevice, url: String, title: String, mimeType: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            val control = renderer.avTransportUrl
                ?: return@withContext Result.failure(IOException("الجهاز لا يدعم التشغيل عن بُعد"))
            try {
                val meta = didlFor(url, title, mimeType)
                val body = "<InstanceID>0</InstanceID><CurrentURI>${escape(url)}</CurrentURI>" +
                    "<CurrentURIMetaData>${escape(meta)}</CurrentURIMetaData>"
                soap(control, SERVICE_AV_TRANSPORT, "SetAVTransportURI", body)
                Result.success(Unit)
            } catch (e: Throwable) {
                Result.failure(IOException(e.message ?: "تعذّر إرسال الملف إلى الجهاز", e))
            }
        }

    suspend fun play(renderer: DlnaDevice): Result<Unit> = transport(renderer, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    suspend fun pause(renderer: DlnaDevice): Result<Unit> = transport(renderer, "Pause", "<InstanceID>0</InstanceID>")
    suspend fun stop(renderer: DlnaDevice): Result<Unit> = transport(renderer, "Stop", "<InstanceID>0</InstanceID>")

    suspend fun seek(renderer: DlnaDevice, positionMs: Long): Result<Unit> = transport(
        renderer,
        "Seek",
        "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>${formatUpnpTime(positionMs)}</Target>",
    )

    suspend fun setVolume(renderer: DlnaDevice, volume: Int): Result<Unit> = withContext(Dispatchers.IO) {
        val control = renderer.renderingControlUrl
            ?: return@withContext Result.failure(IOException("الجهاز لا يدعم التحكم في مستوى الصوت"))
        try {
            soap(
                control,
                SERVICE_RENDERING_CONTROL,
                "SetVolume",
                "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>${volume.coerceIn(0, 100)}</DesiredVolume>",
            )
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(IOException(e.message ?: "تعذّر تعديل مستوى الصوت", e))
        }
    }

    suspend fun transportState(renderer: DlnaDevice): DlnaTransportState? = withContext(Dispatchers.IO) {
        val control = renderer.avTransportUrl ?: return@withContext null
        try {
            val info = soap(control, SERVICE_AV_TRANSPORT, "GetTransportInfo", "<InstanceID>0</InstanceID>")
            val position = soap(control, SERVICE_AV_TRANSPORT, "GetPositionInfo", "<InstanceID>0</InstanceID>")
            val state = extractTag(info, "CurrentTransportState") ?: "STOPPED"
            val duration = parseUpnpTime(extractTag(position, "TrackDuration"))
            val rel = parseUpnpTime(extractTag(position, "RelTime"))
            val uri = extractTag(position, "TrackURI")
            val volume = renderer.renderingControlUrl?.let { rc ->
                runCatching {
                    val v = soap(rc, SERVICE_RENDERING_CONTROL, "GetVolume", "<InstanceID>0</InstanceID><Channel>Master</Channel>")
                    extractTag(v, "CurrentVolume")?.toIntOrNull()
                }.getOrNull()
            }
            DlnaTransportState(state, rel, duration, uri, volume)
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun transport(renderer: DlnaDevice, action: String, body: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val control = renderer.avTransportUrl
                ?: return@withContext Result.failure(IOException("الجهاز لا يدعم التحكم عن بُعد"))
            try {
                soap(control, SERVICE_AV_TRANSPORT, action, body)
                Result.success(Unit)
            } catch (e: Throwable) {
                Result.failure(IOException(e.message ?: "فشل أمر $action", e))
            }
        }

    private fun soap(controlUrl: String, serviceType: String, action: String, body: String): String {
        val envelope = "<?xml version=\"1.0\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>" +
            "<u:$action xmlns:u=\"$serviceType\">$body</u:$action></s:Body></s:Envelope>"
        val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 6000
            readTimeout = 8000
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            setRequestProperty("SOAPACTION", "\"$serviceType#$action\"")
        }
        return try {
            conn.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("استجاب الجهاز برمز HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGet(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 6000
            requestMethod = "GET"
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun extractTag(xml: String, tag: String): String? {
        if (xml.isBlank()) return null
        return try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == tag) {
                    return parser.nextText()
                }
                event = parser.next()
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseDidl(didl: String): List<DlnaNode> {
        if (didl.isBlank()) return emptyList()
        val out = ArrayList<DlnaNode>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(didl))
        var id = ""
        var title = ""
        var container = false
        var url: String? = null
        var mime: String? = null
        var size = 0L
        var duration = 0L
        var childCount = 0
        var active = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "container", "item" -> {
                        active = true
                        container = parser.name == "container"
                        id = parser.getAttributeValue(null, "id").orEmpty()
                        title = ""
                        url = null
                        mime = null
                        size = 0L
                        duration = 0L
                        childCount = parser.getAttributeValue(null, "childCount")?.toIntOrNull() ?: 0
                    }
                    "title" -> if (active) title = parser.nextText()
                    "res" -> if (active) {
                        val protocol = parser.getAttributeValue(null, "protocolInfo").orEmpty()
                        mime = protocol.split(':').getOrNull(2)
                        size = parser.getAttributeValue(null, "size")?.toLongOrNull() ?: 0L
                        duration = parseUpnpTime(parser.getAttributeValue(null, "duration"))
                        url = parser.nextText().trim()
                    }
                }
                XmlPullParser.END_TAG -> if (active && (parser.name == "container" || parser.name == "item")) {
                    active = false
                    out.add(DlnaNode(id, title, container, url, mime, size, duration, childCount))
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun didlFor(url: String, title: String, mimeType: String?): String {
        val protocol = "http-get:*:${mimeType ?: "application/octet-stream"}:*"
        val upnpClass = when {
            mimeType?.startsWith("audio/") == true -> "object.item.audioItem.musicTrack"
            mimeType?.startsWith("image/") == true -> "object.item.imageItem.photo"
            else -> "object.item.videoItem"
        }
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
            "<dc:title>${escape(title)}</dc:title><upnp:class>$upnpClass</upnp:class>" +
            "<res protocolInfo=\"${escape(protocol)}\">${escape(url)}</res></item></DIDL-Lite>"
    }

    private fun resolveUrl(base: String, path: String): String? {
        if (path.isBlank()) return null
        return runCatching { URL(URL(base), path).toString() }.getOrNull()
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    companion object {
        private const val SERVICE_AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"
        private const val SERVICE_RENDERING_CONTROL = "urn:schemas-upnp-org:service:RenderingControl:1"
        private const val SERVICE_CONTENT_DIRECTORY = "urn:schemas-upnp-org:service:ContentDirectory:1"

        fun formatUpnpTime(ms: Long): String {
            val total = (ms / 1000L).coerceAtLeast(0L)
            return String.format(java.util.Locale.US, "%d:%02d:%02d", total / 3600L, (total % 3600L) / 60L, total % 60L)
        }

        fun parseUpnpTime(value: String?): Long {
            if (value.isNullOrBlank()) return 0L
            val parts = value.split(':')
            if (parts.size < 3) return 0L
            val h = parts[0].toLongOrNull() ?: return 0L
            val m = parts[1].toLongOrNull() ?: return 0L
            val s = parts[2].substringBefore('.').toLongOrNull() ?: return 0L
            val fraction = parts[2].substringAfter('.', "").take(3).padEnd(3, '0').toLongOrNull() ?: 0L
            return ((h * 3600L) + (m * 60L) + s) * 1000L + fraction
        }
    }
}