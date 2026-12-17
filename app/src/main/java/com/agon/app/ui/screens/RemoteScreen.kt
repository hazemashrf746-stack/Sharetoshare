package com.agon.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agon.app.core.formatDuration
import com.agon.app.data.model.MediaEntry
import com.agon.app.data.model.MediaKind
import com.agon.app.remote.DlnaDevice
import com.agon.app.remote.DlnaKind
import com.agon.app.remote.DlnaNode
import com.agon.app.remote.RemoteCredentials
import com.agon.app.remote.RemoteFile
import com.agon.app.viewmodel.ActiveRenderer
import com.agon.app.viewmodel.LibraryViewModel
import com.agon.app.viewmodel.RemoteViewModel

@Composable
fun RemoteScreen(
    vm: RemoteViewModel,
    libraryVm: LibraryViewModel,
    onOpenMedia: (List<MediaEntry>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val sessions by vm.sessions.collectAsState()
    val sessionId by vm.sessionId.collectAsState()
    val path by vm.path.collectAsState()
    val files by vm.files.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    val message by vm.message.collectAsState()
    val downloadProgress by vm.downloadProgress.collectAsState()
    val dlnaDevices by vm.dlnaDevices.collectAsState()
    val dlnaScanning by vm.dlnaScanning.collectAsState()
    val dlnaError by vm.dlnaError.collectAsState()
    val dlnaServer by vm.dlnaServer.collectAsState()
    val dlnaNodes by vm.dlnaNodes.collectAsState()
    val castAvailable by vm.castAvailable.collectAsState()
    val castRoutes by vm.castRoutes.collectAsState()
    val castStatus by vm.castStatus.collectAsState()
    val activeRenderer by vm.activeRenderer.collectAsState()
    val dlnaStatus by vm.dlnaStatus.collectAsState()
    val hostKeyPrompt by vm.hostKeyPrompt.collectAsState()

    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("22") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var privateKey by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var useKey by remember { mutableIntStateOf(0) }
    var pendingFile by remember { mutableStateOf<RemoteFile?>(null) }
    var pendingNode by remember { mutableStateOf<DlnaNode?>(null) }

    val renderers: List<ActiveRenderer> = remember(castRoutes, dlnaDevices, castStatus) {
        buildList {
            if (castStatus.connected) add(ActiveRenderer.Cast(castStatus.deviceName))
            dlnaDevices.filter { RemoteViewModel.isRenderer(it) }.forEach { add(ActiveRenderer.Dlna(it)) }
        }
    }
    val current = remember(castStatus, dlnaStatus, activeRenderer) { vm.currentPlayable() }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "الأجهزة والإرسال",
            onBack = onBack,
            action = {
                IconButton(onClick = { vm.scanDlna() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "بحث عن أجهزة")
                }
            },
        )

        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (message != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(message!!, Modifier.weight(1f))
                            TextButton(onClick = { vm.clearMessage() }) { Text("إخفاء") }
                        }
                    }
                }
            }
            if (error != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    ) {
                        Text(
                            text = error!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
            if (downloadProgress != null) {
                item {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text("جارٍ التنزيل… ${((downloadProgress ?: 0f) * 100).toInt()}%")
                        LinearProgressIndicator(
                            progress = { downloadProgress ?: 0f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // ---- active renderer ----
            if (activeRenderer != null) {
                item {
                    val isCast = activeRenderer is ActiveRenderer.Cast
                    val playing = if (isCast) castStatus.playing else dlnaStatus?.state == "PLAYING"
                    val position = if (isCast) castStatus.positionMs else dlnaStatus?.positionMs ?: 0L
                    val duration = if (isCast) castStatus.durationMs else dlnaStatus?.durationMs ?: 0L
                    val volume = if (isCast) castStatus.volume else dlnaStatus?.volume?.let { it / 100f }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Cast, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = activeRenderer!!.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = if (isCast) "Google Cast" else "DLNA / UPnP",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            if (duration > 0) {
                                Slider(
                                    value = position.coerceIn(0L, duration).toFloat(),
                                    onValueChange = { vm.rendererSeek(it.toLong()) },
                                    valueRange = 0f..duration.toFloat(),
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(formatDuration(position), style = MaterialTheme.typography.labelSmall)
                                    Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IconButton(onClick = { if (playing) vm.rendererPause() else vm.rendererPlay() }) {
                                    Icon(
                                        imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (playing) "إيقاف مؤقت" else "تشغيل",
                                    )
                                }
                                IconButton(onClick = { vm.rendererStop() }) {
                                    Icon(Icons.Default.Stop, contentDescription = "إيقاف")
                                }
                                if (volume != null) {
                                    Spacer(Modifier.width(8.dp))
                                    Text("الصوت", style = MaterialTheme.typography.labelMedium)
                                    Slider(
                                        value = volume.coerceIn(0f, 1f),
                                        onValueChange = { vm.rendererVolume(it) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (isCast && castStatus.error != null) {
                                Text(
                                    text = castStatus.error!!,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }

            // ---- send current media ----
            if (current != null && renderers.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("إرسال الملف الحالي", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = current.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(8.dp))
                            renderers.forEach { renderer ->
                                Button(
                                    onClick = { vm.sendToRenderer(current, renderer) },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                ) {
                                    Icon(Icons.Default.Cast, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("إرسال إلى ${renderer.name}")
                                }
                            }
                            Text(
                                text = "يُبث الملف من جهازك عبر الشبكة المحلية أثناء الجلسة فقط، ويتوقف البث عند الانتهاء.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // ---- SFTP ----
            item {
                SectionTitle("جهاز بعيد عبر SSH/SFTP")
                Text(
                    text = "اتصال مشفّر يتطلب اسم مستخدم وكلمة مرور أو مفتاحًا خاصًا. تُحفظ مفاتيح المضيفين فقط بعد موافقتك.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            if (sessionId == null) {
                item {
                    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            OutlinedTextField(
                                value = host,
                                onValueChange = { host = it },
                                label = { Text("المضيف (IP أو اسم)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            Row {
                                OutlinedTextField(
                                    value = port,
                                    onValueChange = { port = it.filter { c -> c.isDigit() } },
                                    label = { Text("المنفذ") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(110.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                OutlinedTextField(
                                    value = username,
                                    onValueChange = { username = it },
                                    label = { Text("اسم المستخدم") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            TabRow(selectedTabIndex = useKey) {
                                Tab(selected = useKey == 0, onClick = { useKey = 0 }, text = { Text("كلمة مرور") })
                                Tab(selected = useKey == 1, onClick = { useKey = 1 }, text = { Text("مفتاح خاص") })
                            }
                            Spacer(Modifier.height(6.dp))
                            if (useKey == 0) {
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("كلمة المرور") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                OutlinedTextField(
                                    value = privateKey,
                                    onValueChange = { privateKey = it },
                                    label = { Text("المفتاح الخاص (PEM)") },
                                    minLines = 3,
                                    maxLines = 6,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = passphrase,
                                    onValueChange = { passphrase = it },
                                    label = { Text("عبارة المرور للمفتاح (اختياري)") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    vm.connect(
                                        RemoteCredentials(
                                            host = host.trim(),
                                            port = port.toIntOrNull() ?: 22,
                                            username = username.trim(),
                                            password = if (useKey == 0) password else null,
                                            privateKeyPem = if (useKey == 1) privateKey else null,
                                            passphrase = passphrase.takeIf { it.isNotBlank() },
                                        ),
                                    )
                                },
                                enabled = host.isNotBlank() && username.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("اتصال")
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { vm.goUp() }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "المجلد الأعلى")
                        }
                        Text(
                            text = path,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { vm.refresh() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "تحديث")
                        }
                        TextButton(onClick = { sessionId?.let { vm.disconnect(it) } }) {
                            Text("إنهاء الجلسة")
                        }
                    }
                }
                if (files.isEmpty() && !loading) {
                    item {
                        Text(
                            "المجلد فارغ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                items(files, key = { it.path }) { file ->
                    val playable = vm.entryFor(file) != null
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = when {
                                    file.isDirectory -> Icons.Default.Folder
                                    playable -> Icons.Default.InsertDriveFile
                                    else -> Icons.Default.InsertDriveFile
                                },
                                contentDescription = null,
                                tint = if (file.isDirectory || playable) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!file.isDirectory) {
                                    Text(
                                        text = com.agon.app.core.formatFileSize(libraryVm.appContext, file.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (file.isDirectory) {
                                TextButton(onClick = { vm.openFolder(file.path) }) { Text("فتح") }
                            } else if (playable) {
                                TextButton(onClick = { pendingFile = file }) { Text("تشغيل") }
                            }
                        }
                    }
                }
            }

            if (sessions.isNotEmpty() && sessionId == null) {
                item {
                    SectionTitle("جلسات سابقة")
                    sessions.forEach { session ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${session.username}@${session.host}:${session.port}", Modifier.weight(1f))
                            TextButton(onClick = { vm.disconnect(session.id) }) { Text("إنهاء") }
                        }
                    }
                }
            }

            // ---- DLNA ----
            item {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                SectionTitle("أجهزة DLNA / UPnP على الشبكة")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.scanDlna() }, enabled = !dlnaScanning) {
                        if (dlnaScanning) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("بحث عن أجهزة")
                    }
                    Spacer(Modifier.width(12.dp))
                    if (dlnaError != null && dlnaDevices.isEmpty()) {
                        Text(
                            text = dlnaError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (dlnaServer == null) {
                items(dlnaDevices, key = { it.udn + it.kind }) { device ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (device.kind == DlnaKind.RENDERER) Icons.Default.Tv else Icons.Default.Dns,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(device.friendlyName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (device.kind == DlnaKind.RENDERER) "مشغّل عن بُعد" else "خادم وسائط",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (device.kind == DlnaKind.SERVER && device.contentDirectoryUrl != null) {
                                TextButton(onClick = { vm.browseDlna(device, null) }) { Text("تصفح") }
                            }
                            if (RemoteViewModel.isRenderer(device)) {
                                TextButton(onClick = {
                                    val entry = vm.currentPlayable()
                                    if (entry == null) {
                                        vm.notify("شغّل ملفًا أولًا ثم أرسله إلى هذا الجهاز")
                                    } else {
                                        vm.sendToRenderer(entry, ActiveRenderer.Dlna(device))
                                    }
                                }) { Text("إرسال") }
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { vm.dlnaUp() }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
                        }
                        Text(
                            text = dlnaServer!!.friendlyName,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                items(dlnaNodes, key = { it.id }) { node ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (node.isContainer) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = node.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!node.isContainer && node.durationMs > 0) {
                                    Text(
                                        text = formatDuration(node.durationMs),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (node.isContainer) {
                                TextButton(onClick = { vm.browseDlna(dlnaServer!!, node) }) { Text("فتح") }
                            } else if (node.url != null) {
                                TextButton(onClick = { pendingNode = node }) { Text("تشغيل") }
                            }
                        }
                    }
                }
            }

            // ---- Google Cast ----
            item {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                SectionTitle("أجهزة Google Cast")
                if (!castAvailable) {
                    Text(
                        text = "الإرسال عبر Google Cast غير متاح على هذا الجهاز (خدمات Google Play غير متوفرة).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                } else if (castRoutes.isEmpty()) {
                    Text(
                        text = "لم يُعثر على أجهزة Cast على الشبكة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            if (castAvailable) {
                items(castRoutes, key = { it.id }) { route ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Cast, contentDescription = null)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(route.name, style = MaterialTheme.typography.bodyLarge)
                                if (route.description != null) {
                                    Text(
                                        text = route.description!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (route.selected || castStatus.connected) {
                                TextButton(onClick = { vm.disconnectCast() }) { Text("قطع") }
                            } else {
                                TextButton(onClick = { vm.connectCast(route.id) }) { Text("اتصال") }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(48.dp)) }
        }
    }

    hostKeyPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { vm.resolveHostKey(false) },
            title = { Text("التحقق من مفتاح المضيف") },
            text = {
                Column {
                    Text("المضيف: ${prompt.host}")
                    Text("النوع: ${prompt.keyType.ifBlank { "غير معروف" }}")
                    Text("البصمة: ${prompt.fingerprint.ifBlank { "غير متوفرة" }}")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "إذا وافقت، سيُحفظ هذا المفتاح على جهازك فقط، وسيُرفض الاتصال إذا تغيّر لاحقًا.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { vm.resolveHostKey(true) }) { Text("موثوق") } },
            dismissButton = { TextButton(onClick = { vm.resolveHostKey(false) }) { Text("رفض") } },
        )
    }

    pendingFile?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingFile = null },
            title = { Text(file.name) },
            text = { Text("اختر طريقة التشغيل: البث المباشر يقرأ الملف عبر الشبكة دون تنزيله كاملًا.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingFile = null
                    vm.playRemote(file, downloadFirst = false) { entry -> onOpenMedia(listOf(entry), 0) }
                }) { Text("بث مباشر") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingFile = null
                    vm.playRemote(file, downloadFirst = true) { entry -> onOpenMedia(listOf(entry), 0) }
                }) { Text("تنزيل ثم التشغيل") }
            },
        )
    }

    pendingNode?.let { node ->
        AlertDialog(
            onDismissRequest = { pendingNode = null },
            title = { Text(node.title) },
            text = { Text("سيتم تشغيل الملف من خادم DLNA عبر الشبكة.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingNode = null
                    vm.playDlnaNode(node) { entry -> onOpenMedia(listOf(entry), 0) }
                }) { Text("تشغيل هنا") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingNode = null
                    val renderer = renderers.firstOrNull { it is ActiveRenderer.Dlna }
                    if (renderer != null) {
                        vm.playDlnaNode(node) { entry -> vm.sendToRenderer(entry, renderer) }
                    }
                }, enabled = renderers.any { it is ActiveRenderer.Dlna }) { Text("إرسال إلى مشغّل") }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}