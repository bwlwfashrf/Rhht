package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ExternalSourceEntity
import com.example.data.sources.DEFAULT_REMOTE_GENRES
import com.example.data.sources.RemoteChapterItem
import com.example.data.sources.RemoteGenreOption
import com.example.data.sources.RemoteMangaItem
import com.example.viewmodel.RemoteDetailState
import com.example.viewmodel.SourceSearchState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(
    sources: List<ExternalSourceEntity>,
    activeSource: ExternalSourceEntity?,
    query: String,
    selectedGenre: RemoteGenreOption,
    searchState: SourceSearchState,
    remoteDetail: RemoteDetailState,
    onSelectSource: (ExternalSourceEntity) -> Unit,
    onOpenWebSource: (String, String) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectGenre: (RemoteGenreOption) -> Unit,
    onSearch: () -> Unit,
    onOpenRemoteManga: (ExternalSourceEntity, RemoteMangaItem) -> Unit,
    onDismissRemoteDetail: () -> Unit,
    onOpenOrDownloadChapter: (RemoteChapterItem, Boolean) -> Unit,
    onAddManualSource: (name: String, url: String, lang: String, type: String, allowOffline: Boolean) -> Result<Unit>,
    onDeleteCustomSource: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }

    if (remoteDetail.manga != null) {
        BackHandler(onBack = onDismissRemoteDetail)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("sources_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Banner
        item {
            SourcesBanner(onAddSource = { showAddDialog = true })
        }

        // Copyright & Terms respect notice
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Policy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "يحترم التطبيق حقوق النشر وشروط المواقع: لا يتجاوز الحماية أو الجدران المدفوعة، ويتيح القراءة الآمنة داخل التطبيق.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Sources Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("المصادر المتاحة (${sources.size})", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { showAddDialog = true }, modifier = Modifier.testTag("add_source_btn")) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة مصدر")
                }
            }
        }

        items(sources, key = { it.id }) { source ->
            SourceItemCard(
                source = source,
                isSelected = activeSource?.id == source.id,
                onClick = {
                    if (source.type == ExternalSourceEntity.TYPE_WEBVIEW) {
                        onOpenWebSource(source.name, source.baseUrl)
                    } else {
                        onSelectSource(source)
                    }
                },
                onDelete = if (!source.isBuiltIn) {
                    { onDeleteCustomSource(source.id) }
                } else null
            )
        }

        // Search Bar & Genre Filter for API / OPDS sources
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("البحث في الكتالوج العام", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("ابحث عن مانجا أو مانهوا بالاسم...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = onSearch, modifier = Modifier.testTag("source_search_submit")) {
                            Icon(Icons.Filled.Public, contentDescription = "بحث")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("source_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DEFAULT_REMOTE_GENRES.forEach { genre ->
                        FilterChip(
                            selected = selectedGenre.id == genre.id,
                            onClick = { onSelectGenre(genre) },
                            label = { Text(genre.labelAr) }
                        )
                    }
                }
            }
        }

        // Search Results
        when (searchState) {
            SourceSearchState.Idle -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "اختر «MangaDex» أو «Internet Archive» أو اكتب اسم مانجا واضغط بحث لاستعراض الفصول المتاحة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
            SourceSearchState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
            is SourceSearchState.Error -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = searchState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
            is SourceSearchState.Success -> {
                if (searchState.items.isEmpty()) {
                    item {
                        Text(
                            "لم يتم العثور على نتائج مطابقة.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                } else {
                    items(searchState.items, key = { "${it.sourceId}_${it.id}" }) { item ->
                        val src = activeSource ?: sources.firstOrNull { it.id == item.sourceId }
                        RemoteMangaRowCard(
                            item = item,
                            onClick = {
                                if (src != null) onOpenRemoteManga(src, item)
                            }
                        )
                    }
                }
            }
        }
    }

    // Remote Manga Chapter Sheet
    if (remoteDetail.manga != null && remoteDetail.source != null) {
        val manga = remoteDetail.manga
        val source = remoteDetail.source
        ModalBottomSheet(onDismissRequest = onDismissRemoteDetail) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsyncImage(
                        model = manga.coverUrl.ifBlank { R.drawable.img_empty_library },
                        contentDescription = manga.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(74.dp)
                            .aspectRatio(0.7f)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(manga.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                        Text(manga.author, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (manga.description.isNotBlank()) {
                            Text(
                                manga.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        onDismissRemoteDetail()
                        onOpenWebSource(manga.title, manga.webUrl)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("فتح الصفحة الرسمية داخل القارئ")
                }

                if (remoteDetail.isPreparingChapter) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(remoteDetail.statusMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                }
                remoteDetail.error?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Text("الفصول المتاحة (${remoteDetail.chapters.size})", style = MaterialTheme.typography.titleSmall)

                if (remoteDetail.isLoadingChapters) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(remoteDetail.chapters, key = { it.id }) { chapter ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(chapter.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${chapter.language.uppercase()} • ${chapter.publishDate}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (source.supportsOfflineDownload) {
                                        IconButton(
                                            enabled = !remoteDetail.isPreparingChapter,
                                            onClick = { onOpenOrDownloadChapter(chapter, true) }
                                        ) {
                                            Icon(
                                                Icons.Filled.CloudDownload,
                                                contentDescription = "تحميل للقراءة دون إنترنت",
                                                tint = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                    Button(
                                        enabled = !remoteDetail.isPreparingChapter,
                                        onClick = { onOpenOrDownloadChapter(chapter, false) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("قراءة")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddManualSourceDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, url, lang, type, offline ->
                val result = onAddManualSource(name, url, lang, type, offline)
                if (result.isSuccess) showAddDialog = false
                result
            }
        )
    }
}

@Composable
private fun SourcesBanner(onAddSource: () -> Unit) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_sources_banner)
    } else null

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(22.dp))
    ) {
        AsyncImage(
            model = R.drawable.img_sources_banner,
            contentDescription = "المصادر الخارجية",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.25f), Color(0xFF0E1117).copy(alpha = 0.90f))
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("المصادر والمواقع الخارجية", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    "ابحث واقرأ وحمّل الفصول المتاحة، أو أضف مصادرك العربية والإنجليزية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onAddSource) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SourceItemCard(
    source: ExternalSourceEntity,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("source_card_${source.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = when (source.type) {
                    ExternalSourceEntity.TYPE_WEBVIEW -> Icons.Filled.Language
                    ExternalSourceEntity.TYPE_OPDS -> Icons.Filled.MenuBook
                    else -> Icons.Filled.Public
                },
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(source.name, style = MaterialTheme.typography.titleSmall)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when (source.language) {
                                "ar" -> "عربي"
                                "en" -> "EN"
                                else -> "متعدد"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    source.description.ifBlank { source.baseUrl },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "حذف المصدر", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun RemoteMangaRowCard(item: RemoteMangaItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = item.coverUrl.ifBlank { R.drawable.img_empty_library },
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    item.author,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (item.genres.isNotEmpty()) {
                    Text(
                        item.genres.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AddManualSourceDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String, Boolean) -> Result<Unit>
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var lang by remember { mutableStateOf("ar") }
    var type by remember { mutableStateOf(ExternalSourceEntity.TYPE_WEBVIEW) }
    var allowOffline by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة مصدر مانهوا يدويًا") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم المصدر") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("رابط HTTPS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("لغة المصدر", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ar" to "عربي", "en" to "إنجليزي", "multi" to "متعدد").forEach { (code, label) ->
                        FilterChip(
                            selected = lang == code,
                            onClick = { lang = code },
                            label = { Text(label) }
                        )
                    }
                }
                Text("نوع المصدر", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        ExternalSourceEntity.TYPE_WEBVIEW to "موقع ويب",
                        ExternalSourceEntity.TYPE_OPDS to "OPDS",
                        ExternalSourceEntity.TYPE_JSON_CUSTOM to "JSON"
                    ).forEach { (code, label) ->
                        FilterChip(
                            selected = type == code,
                            onClick = { type = code },
                            label = { Text(label) }
                        )
                    }
                }
                if (type != ExternalSourceEntity.TYPE_WEBVIEW) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("السماح بالتحميل دون إنترنت", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = allowOffline, onCheckedChange = { allowOffline = it })
                    }
                }
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val res = onConfirm(name, url, lang, type, allowOffline)
                if (res.isFailure) errorMsg = res.exceptionOrNull()?.localizedMessage
            }) { Text("إضافة") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
