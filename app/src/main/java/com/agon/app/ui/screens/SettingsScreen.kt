package com.agon.app.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agon.app.R
import com.agon.app.core.SubtitleFormats
import com.agon.app.data.model.AppSettings
import com.agon.app.viewmodel.LibraryViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    vm: LibraryViewModel,
    onBack: () -> Unit,
) {
    val settings by vm.settings.collectAsState()
    val capabilities = vm.capabilities
    var confirmClear by remember { mutableStateOf(false) }
    var showCapabilities by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "الإعدادات", onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(bottom = 96.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            item { SettingsSection("التشغيل") }
            item {
                ListItem(
                    headlineContent = { Text("مقدار التقديم والتأخير") },
                    supportingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 15, 30).forEach { value ->
                                FilterChip(
                                    selected = settings.seekStepSec == value,
                                    onClick = { vm.updateSettings { it.copy(seekStepSec = value) } },
                                    label = { Text("$value ث") },
                                )
                            }
                        }
                    },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("عند إعادة فتح فيديو") },
                    supportingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("ask" to "اسألني", "resume" to "متابعة", "restart" to "من البداية").forEach { (key, label) ->
                                FilterChip(
                                    selected = settings.resumeMode == key,
                                    onClick = { vm.updateSettings { it.copy(resumeMode = key) } },
                                    label = { Text(label) },
                                )
                            }
                        }
                    },
                )
            }
            item {
                SwitchRow(
                    title = "إيماءات اللمس",
                    subtitle = "السحب للتنقل والسطوع والصوت",
                    checked = settings.gesturesEnabled,
                    onChange = { value -> vm.updateSettings { it.copy(gesturesEnabled = value) } },
                )
            }
            item {
                SwitchRow(
                    title = "النقر المزدوج للتقديم والتأخير",
                    subtitle = "على الجانبين الأيمن والأيسر من الشاشة",
                    checked = settings.doubleTapSeek,
                    onChange = { value -> vm.updateSettings { it.copy(doubleTapSeek = value) } },
                )
            }
            if (capabilities.pictureInPictureSupported && !capabilities.isTelevision) {
                item {
                    SwitchRow(
                        title = "نافذة عائمة تلقائية",
                        subtitle = "عند مغادرة التطبيق أثناء تشغيل فيديو",
                        checked = settings.autoPip,
                        onChange = { value -> vm.updateSettings { it.copy(autoPip = value) } },
                    )
                }
            }
            item {
                SwitchRow(
                    title = "تذكّر مستوى السطوع",
                    subtitle = "حفظ آخر سطوع ضبطته في مشغل الفيديو",
                    checked = settings.rememberBrightness,
                    onChange = { value -> vm.updateSettings { it.copy(rememberBrightness = value) } },
                )
            }

            item { SettingsSection("الترجمة") }
            item {
                SwitchRow(
                    title = "إظهار الترجمة",
                    subtitle = "المضمّنة والخارجية المدعومة",
                    checked = settings.subtitleEnabled,
                    onChange = { value -> vm.updateSettings { it.copy(subtitleEnabled = value) } },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("حجم نص الترجمة") },
                    supportingContent = {
                        Slider(
                            value = settings.subtitleSizeScale,
                            onValueChange = { value -> vm.updateSettings { it.copy(subtitleSizeScale = value) } },
                            valueRange = 0.5f..2.5f,
                        )
                    },
                    trailingContent = { Text("${(settings.subtitleSizeScale * 100).roundToInt()}%") },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("الموضع العمودي") },
                    supportingContent = {
                        Slider(
                            value = settings.subtitleBottomFraction,
                            onValueChange = { value -> vm.updateSettings { it.copy(subtitleBottomFraction = value) } },
                            valueRange = 0f..0.45f,
                        )
                    },
                    trailingContent = { Text("${(settings.subtitleBottomFraction * 100).roundToInt()}%") },
                )
            }
            item {
                SwitchRow(
                    title = "خلفية خلف نص الترجمة",
                    subtitle = null,
                    checked = settings.subtitleBackground,
                    onChange = { value -> vm.updateSettings { it.copy(subtitleBackground = value) } },
                )
            }

            item { SettingsSection("المظهر") }
            item {
                ListItem(
                    headlineContent = { Text("السمة") },
                    supportingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("system" to "النظام", "light" to "فاتح", "dark" to "داكن").forEach { (key, label) ->
                                FilterChip(
                                    selected = settings.themeMode == key,
                                    onClick = { vm.updateSettings { it.copy(themeMode = key) } },
                                    label = { Text(label) },
                                )
                            }
                        }
                    },
                )
            }

            item { SettingsSection("المكتبة") }
            item {
                SwitchRow(
                    title = "تضمين وحدة التخزين الداخلية",
                    subtitle = "فحص مجلدات النظام أيضًا",
                    checked = settings.includeInternal,
                    onChange = { value -> vm.updateSettings { it.copy(includeInternal = value) } },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("إعادة فهرسة المكتبة") },
                    supportingContent = { Text("فحص شامل لملفات الفيديو والصوت والصور") },
                    trailingContent = {
                        Button(onClick = { vm.rescan() }) { Text("فحص") }
                    },
                )
            }

            item { SettingsSection("الخصوصية") }
            item {
                SwitchRow(
                    title = "وضع الخصوصية",
                    subtitle = "عدم حفظ سجل التشغيل ومواضع التوقف",
                    checked = settings.incognito,
                    onChange = { value -> vm.updateSettings { it.copy(incognito = value) } },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("مسح السجل ومواضع التشغيل") },
                    supportingContent = { Text("لا تُرفع أي بيانات إلى أي خادم") },
                    trailingContent = {
                        TextButton(onClick = { confirmClear = true }) { Text("مسح") }
                    },
                )
            }

            item { SettingsSection("قدرات الجهاز") }
            item {
                ListItem(
                    headlineContent = { Text("عرض القدرات المكتشفة") },
                    supportingContent = { Text("الترميز، PiP، الإرسال، الترجمة، البلوتوث") },
                    trailingContent = {
                        TextButton(onClick = { showCapabilities = true }) { Text("عرض") }
                    },
                )
            }

            item { SettingsSection("حول") }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(R.drawable.app_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Share to Share", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "الإصدار 1.0 — يعمل محليًا بالكامل",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("مسح السجل؟") },
            text = { Text("سيتم حذف سجل التشغيل ومواضع التوقف المحفوظة على هذا الجهاز.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    vm.clearHistory()
                }) { Text("مسح") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("إلغاء") } },
        )
    }

    if (showCapabilities) {
        CapabilitiesDialog(vm = vm, onDismiss = { showCapabilities = false })
    }
}

@Composable
private fun SettingsSection(title: String) {
    Column {
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        HorizontalDivider()
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

@Composable
private fun CapabilitiesDialog(vm: LibraryViewModel, onDismiss: () -> Unit) {
    val capabilities = vm.capabilities
    val castAvailable by com.agon.app.App.container(vm.appContext).cast.available.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } },
        title = { Text("قدرات الجهاز") },
        text = {
            LazyColumn(Modifier.height(420.dp)) {
                item {
                    CapabilityRow(
                        icon = Icons.Default.PhoneAndroid,
                        label = "الجهاز",
                        value = "${capabilities.deviceModel} · Android ${capabilities.androidVersion}",
                    )
                }
                item {
                    CapabilityRow(
                        icon = Icons.Default.Tv,
                        label = "وضع التلفزيون",
                        value = if (capabilities.isTelevision) "نعم — واجهة أفقية وأزرار كبيرة" else "لا",
                    )
                }
                item {
                    CapabilityRow(
                        icon = Icons.Default.PictureInPictureAlt,
                        label = "نافذة عائمة (PiP)",
                        value = if (capabilities.pictureInPictureSupported) "مدعومة" else "غير مدعومة",
                    )
                }
                item {
                    CapabilityRow(
                        icon = Icons.Default.Bluetooth,
                        label = "البلوتوث",
                        value = if (capabilities.bluetoothSupported) "مدعوم — أزرار السماعات عبر جلسة الوسائط" else "غير مدعوم",
                    )
                }
                item {
                    CapabilityRow(
                        icon = Icons.Default.Cast,
                        label = "Google Cast",
                        value = if (castAvailable) "متاح" else "غير متاح على هذا الجهاز",
                    )
                }
                item {
                    CapabilityRow(
                        icon = Icons.Default.Memory,
                        label = "التسريع العتادي",
                        value = capabilities.hardwareAccelerationSummary,
                    )
                }
                item {
                    CapabilityRow(
                        icon = Icons.Default.Subtitles,
                        label = "صيغ الترجمة الخارجية",
                        value = SubtitleFormats.all.joinToString("، ") { it.label },
                    )
                }
                item {
                    CapabilityRow(
                        icon = Icons.Default.Subtitles,
                        label = "الترجمة المضمّنة",
                        value = SubtitleFormats.embedded.joinToString("، "),
                    )
                }
                if (capabilities.hdrTypes.isNotEmpty()) {
                    item {
                        CapabilityRow(
                            icon = Icons.Default.DeveloperMode,
                            label = "HDR",
                            value = capabilities.hdrTypes.joinToString("، "),
                        )
                    }
                }
                item {
                    Text(
                        text = "مفككات الترميز",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(capabilities.codecProfileSummary().size) { index ->
                    val (label, state) = capabilities.codecProfileSummary()[index]
                    CapabilityRow(
                        icon = Icons.Default.Security,
                        label = label,
                        value = state,
                    )
                }
                item {
                    Text(
                        text = "صيغ الفيديو المتاحة: " + capabilities.videoMimeTypesSupported().joinToString("، "),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                item {
                    Text(
                        text = "صيغ الصوت المتاحة: " + capabilities.audioMimeTypesSupported().joinToString("، "),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
            }
        },
    )
}

@Composable
private fun CapabilityRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}