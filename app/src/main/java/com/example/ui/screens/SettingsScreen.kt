package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AppPreferences
import com.example.core.ReadingMode
import com.example.core.SourceLanguage
import com.example.core.ThemeMode
import com.example.core.TranslationProvider
import com.example.core.TranslationQuality
import com.example.data.local.GgufModelEntity
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    ggufModels: List<GgufModelEntity>,
    cacheSizeBytes: Long,
    onUpdatePreferences: ((AppPreferences) -> AppPreferences) -> Unit,
    onImportGgufClick: () -> Unit,
    onActivateGguf: (String) -> Unit,
    onDeleteGguf: (GgufModelEntity) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("الإعدادات والأداء", style = MaterialTheme.typography.headlineSmall)
        }

        // Theme & Device Optimization (OPPO A77s)
        item {
            SettingsCard(title = "المظهر وتحسين الأداء", icon = Icons.Filled.DarkMode) {
                Text("السمة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onUpdatePreferences { it.copy(themeMode = mode) } },
                            label = { Text(mode.labelAr) },
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                        )
                    }
                }
                SettingsToggleRow(
                    title = "وضع الذاكرة الخفيفة (OPPO A77s)",
                    subtitle = "يقلّل استهلاك الرام عبر ضبط دقة عرض الصفحات وتفعيل وضع توفير البيانات في MangaDex.",
                    checked = preferences.lowRamMode,
                    onCheckedChange = { enabled -> onUpdatePreferences { it.copy(lowRamMode = enabled) } }
                )
            }
        }

        // AI Translation Provider & Quality
        item {
            SettingsCard(title = "محرك الترجمة وجودة الذكاء الاصطناعي", icon = Icons.Filled.Translate) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TranslationProvider.entries.forEach { provider ->
                        val selected = preferences.translationProvider == provider
                        Surface(
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = RoundedCornerShape(14.dp),
                            onClick = { onUpdatePreferences { it.copy(translationProvider = provider) } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(provider.labelAr, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        provider.descriptionAr,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (preferences.translationProvider == TranslationProvider.CUSTOM_OPENAI_VISION ||
                    preferences.translationProvider == TranslationProvider.LIBRE_TRANSLATE
                ) {
                    OutlinedTextField(
                        value = preferences.customEndpointUrl,
                        onValueChange = { url -> onUpdatePreferences { it.copy(customEndpointUrl = url) } },
                        label = { Text("رابط الخادم (HTTPS Endpoint)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = preferences.customApiKey,
                        onValueChange = { key -> onUpdatePreferences { it.copy(customApiKey = key) } },
                        label = { Text("مفتاح API (اختياري)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (preferences.translationProvider == TranslationProvider.CUSTOM_OPENAI_VISION) {
                        OutlinedTextField(
                            value = preferences.customModelName,
                            onValueChange = { m -> onUpdatePreferences { it.copy(customModelName = m) } },
                            label = { Text("اسم النموذج (مثال: gpt-4o-mini)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Text("جودة وسرعة الترجمة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TranslationQuality.entries.forEach { q ->
                        FilterChip(
                            selected = preferences.translationQuality == q,
                            onClick = { onUpdatePreferences { it.copy(translationQuality = q) } },
                            label = { Text(q.labelAr.substringBefore(" ")) }
                        )
                    }
                }
                Text(
                    preferences.translationQuality.descriptionAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("اللغة المصدر", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SourceLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = preferences.sourceLanguage == lang,
                            onClick = { onUpdatePreferences { it.copy(sourceLanguage = lang) } },
                            label = { Text(lang.labelAr.substringBefore(" ")) }
                        )
                    }
                }

                SettingsToggleRow(
                    title = "ترجمة المؤثرات الصوتية (SFX)",
                    subtitle = "يتضمن الأصوات والعناوين العائمة خارج الفقاعات.",
                    checked = preferences.translateSfx,
                    onCheckedChange = { v -> onUpdatePreferences { it.copy(translateSfx = v) } }
                )
            }
        }

        // Reading & Auto-Advance Settings
        item {
            SettingsCard(title = "القراءة والانتقال التلقائي", icon = Icons.Filled.Speed) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReadingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.readingMode == mode,
                            onClick = { onUpdatePreferences { it.copy(readingMode = mode) } },
                            label = { Text(mode.labelAr, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Column {
                    Text(
                        "زمن الانتقال التلقائي: ${preferences.autoAdvanceSeconds} ثانية",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = preferences.autoAdvanceSeconds.toFloat(),
                        onValueChange = { s -> onUpdatePreferences { it.copy(autoAdvanceSeconds = s.roundToInt()) } },
                        valueRange = 2f..20f
                    )
                }
                SettingsToggleRow(
                    title = "الانتقال التلقائي للفصل التالي",
                    subtitle = "يفتح الفصل التالي تلقائيًا عند الوصول إلى آخر صفحة.",
                    checked = preferences.autoNextChapter,
                    onCheckedChange = { v -> onUpdatePreferences { it.copy(autoNextChapter = v) } }
                )
            }
        }

        // GGUF Offline Models Section
        item {
            SettingsCard(title = "نماذج GGUF المحلية (دون إنترنت)", icon = Icons.Filled.Memory) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ملاحظة فنية شفافة: يتيح التطبيق استيراد ملفات GGUF وفحص ترويستها (النسخة، عدد الموترات، وتوافق الرام مع OPPO A77s). تشغيل الاستدلال الفعلي للنموذج دون إنترنت يتطلب تجميع محرك llama.cpp الأصلي (JNI/NDK) داخل نسخة APK مخصصة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                Button(
                    onClick = onImportGgufClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_gguf_btn")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("استيراد وفحص ملف .gguf")
                }

                if (ggufModels.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ggufModels.forEach { model ->
                            GgufModelRow(
                                model = model,
                                onActivate = { onActivateGguf(model.id) },
                                onDelete = { onDeleteGguf(model) }
                            )
                        }
                    }
                }
            }
        }

        // Storage & Cache
        item {
            SettingsCard(title = "التخزين والملفات المؤقتة", icon = Icons.Filled.Storage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("المساحة المستخدمة", style = MaterialTheme.typography.titleSmall)
                        Text(formatBytes(cacheSizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    OutlinedButton(onClick = onClearCache) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تنظيف المؤقت")
                    }
                }
            }
        }

        // Version & Update Guide
        item {
            SettingsCard(title = "حول التطبيق وطريقة التحديث", icon = Icons.Filled.Info) {
                Text(
                    "ترجمان المانجا • الإصدار ${BuildConfig.VERSION_NAME} (Android 14+)",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "للتحديث مستقبلًا دون فقدان مكتبتك وترجماتك: احتفظ بنفس معرّف التطبيق (applicationId) ومفتاح التوقيع (Keystore)، ثم ارفع رقم versionCode وأعد بناء ملف APK وثبّته فوق النسخة الحالية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun GgufModelRow(
    model: GgufModelEntity,
    onActivate: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(model.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "GGUF v${model.ggufVersion} • ${model.quantizationHint} • ${formatBytes(model.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (model.compatibleWithLowRam) "مناسب لذاكرة OPPO A77s" else "تحذير: الحجم كبير على الهواتف المتوسطة",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (model.compatibleWithLowRam) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                )
            }
            FilterChip(
                selected = model.isActive,
                onClick = onActivate,
                label = { Text(if (model.isActive) "نشط" else "تحديد") }
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "حذف النموذج", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format("%.2f جيجابايت", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format("%.1f ميجابايت", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format("%.0f كيلوبايت", bytes / 1024.0)
    else -> "0 كيلوبايت"
}
